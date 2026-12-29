package com.dropflow.support.notification;

import com.dropflow.support.event.EventLevel;
import com.dropflow.support.event.SystemEventLog;
import com.dropflow.support.security.Roles;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import static com.dropflow.support.event.EventLevel.INFO;
import static com.dropflow.support.event.EventLevel.WARNING;

/** Which event tells what to whom (Documentation/contracts/m7.md section 4). An event not listed here notifies nobody. */
final class NotificationRules {

    /** A notification before it is saved. */
    record Draft(String recipient, NotificationTopic topic, EventLevel level, String message, String targetId) {
    }

    /** {@code merchantId}: owner of the order, null when unknown. */
    static List<Draft> of(SystemEventLog event, String merchantId) {
        List<Draft> drafts = new ArrayList<>();
        String order = event.getOrderId();
        String merchant = merchantId == null ? null : Recipient.merchant(merchantId);

        switch (event.getEventType()) {
            case "STOCK_LOW_ALERT" -> {
                String supplierId = text(event, "supplierId");
                String left = text(event, "remainingSharedStock");
                String sku = text(event, "variantSku");
                add(drafts, supplierId == null ? null : Recipient.supplier(supplierId), NotificationTopic.STOCK, WARNING,
                        ("0".equals(left) ? "Rupture de stock" : "Stock faible") + (sku == null ? "" : " : " + sku)
                                + (left == null || "0".equals(left) ? "" : ", reste " + left), text(event, "productId"));
            }
            case "EXTERNAL_ORDER_IMPORTED" -> {
                String amount = money(event, "totalAmount");
                add(drafts, merchant, NotificationTopic.ORDER, INFO,
                        "Nouvelle commande de votre boutique" + (amount == null ? "" : " : " + amount), null);
                add(drafts, Recipient.role(Roles.AGENT), NotificationTopic.CALL, INFO, "Nouvelle commande à confirmer", null);
            }
            case "WEBHOOK_SYNC_FAILED" -> add(drafts, Recipient.role(Roles.ADMIN), NotificationTopic.SHOP, WARNING,
                    "Une commande de boutique n'a pas pu être importée", null);
            case "ORDER_CONFIRMED" -> {
                add(drafts, merchant, NotificationTopic.ORDER, INFO, "Commande #" + order + " confirmée par le client", order);
                add(drafts, Recipient.role(Roles.LOGISTICS), NotificationTopic.PARCEL, INFO,
                        "Commande #" + order + " à préparer", null);
            }
            case "ORDER_CANCELLED" -> add(drafts, merchant, NotificationTopic.ORDER, WARNING,
                    "Commande #" + order + " annulée" + because(event), order);
            case "PARCEL_DELIVERED" -> add(drafts, merchant, NotificationTopic.ORDER, INFO,
                    "Commande #" + order + " livrée", order);
            // The merchant is not told here: M3 cancels the order, and ORDER_CANCELLED tells it with the reason
            case "SHIPMENT_STATUS_UPDATED" -> {
                if ("FAILED".equals(text(event, "status"))) {
                    add(drafts, Recipient.role(Roles.ADMIN), NotificationTopic.PARCEL, WARNING,
                            "Livraison échouée, commande #" + order + because(event), null);
                }
            }
            case "PROFIT_CREDITED" -> {
                String amount = money(event, "netProfitAdded");
                add(drafts, merchant, NotificationTopic.FINANCE, INFO,
                        (amount == null ? "Gain ajouté" : amount + " ajoutés") + " à votre solde, commande #" + order, null);
            }
            case "EXCHANGE_LOGGED" -> exchange(drafts, event, merchant);
            default -> {
                // e.g. WEBHOOK_RECEIVED: the import that follows is the useful news
            }
        }
        return drafts;
    }

    private static void exchange(List<Draft> drafts, SystemEventLog event, String merchant) {
        String id = text(event, "exchangeId");
        String status = text(event, "status");
        if (id == null || status == null) {
            return;
        }
        String exchange = "Échange #" + id;
        switch (status) {
            case "PENDING_VERIFICATION" -> add(drafts, Recipient.role(Roles.LOGISTICS), NotificationTopic.EXCHANGE, INFO,
                    exchange + " : article à contrôler", id);
            case "INSPECTED" -> add(drafts, Recipient.role(Roles.ADMIN), NotificationTopic.EXCHANGE, INFO,
                    exchange + " : décision à prendre", id);
            case "APPROVED" -> add(drafts, merchant, NotificationTopic.EXCHANGE, INFO, exchange + " accepté", id);
            case "REJECTED" -> add(drafts, merchant, NotificationTopic.EXCHANGE, WARNING, exchange + " refusé" + because(event), id);
            default -> {
                // CANCELLED: nothing left to do
            }
        }
    }

    private static void add(List<Draft> drafts, String recipient, NotificationTopic topic, EventLevel level,
                            String message, String targetId) {
        if (recipient != null) {
            drafts.add(new Draft(recipient, topic, level, message, targetId));
        }
    }

    private static String because(SystemEventLog event) {
        String reason = text(event, "reason");
        return reason == null ? "" : " : " + reason;
    }

    private static String money(SystemEventLog event, String field) {
        try {
            String value = text(event, field);
            return value == null ? null : String.format(Locale.FRANCE, "%.2f TND", new BigDecimal(value));
        } catch (NumberFormatException notANumber) {
            return null;
        }
    }

    private static String text(SystemEventLog event, String field) {
        Object value = event.getPayload().get(field);
        return value == null || value.toString().isBlank() ? null : value.toString();
    }

    private NotificationRules() {
    }
}
