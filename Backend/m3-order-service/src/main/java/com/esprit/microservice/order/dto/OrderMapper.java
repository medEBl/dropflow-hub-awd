package com.esprit.microservice.order.dto;

import com.esprit.microservice.order.entity.ConfirmationAttempt;
import com.esprit.microservice.order.entity.Customer;
import com.esprit.microservice.order.entity.Order;
import com.esprit.microservice.order.entity.OrderItem;
import com.esprit.microservice.order.entity.OrderStatusHistory;

import java.math.BigDecimal;
import java.util.List;

// Meme style que JobMapper de l'atelier : methodes statiques entite <-> DTO
public class OrderMapper {

    private OrderMapper() {
    }

    public static Customer toEntity(CustomerRequest request) {
        return new Customer(request.fullName(), request.phone(), request.address(), request.city());
    }

    public static OrderItem toEntity(OrderItemRequest request) {
        return new OrderItem(request.productId(), request.variantSku(), request.quantity(),
                request.supplierPrice(), request.sellingPrice());
    }

    // Construit la commande avec ses items (le client est ajoute par le service apres sauvegarde)
    public static Order toEntity(OrderRequest request) {
        Order order = new Order();
        order.setExternalId(request.externalId());
        order.setSource(request.source());
        order.setMerchantId(request.merchantId());
        request.items().forEach(item -> order.addItem(toEntity(item)));

        BigDecimal total = request.totalAmount();
        if (total == null) {
            total = totalOf(request.items());
        }
        order.setTotalAmount(total);
        return order;
    }

    // Somme des lignes : prix de vente x quantite
    public static BigDecimal totalOf(List<OrderItemRequest> items) {
        return items.stream()
                .map(i -> i.sellingPrice().multiply(BigDecimal.valueOf(i.quantity())))
                .reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    public static OrderResponse toResponse(Order order) {
        Customer c = order.getCustomer();
        CustomerResponse customer = c == null ? null
                : new CustomerResponse(c.getId(), c.getFullName(), c.getPhone(), c.getAddress(), c.getCity());
        return new OrderResponse(
                order.getId(), order.getExternalId(), order.getSource(), order.getMerchantId(),
                order.getStatus(), order.getTotalAmount(), order.getAssignedAgentId(), order.getNotes(),
                order.getCreatedAt(), customer,
                order.getItems().stream().map(OrderMapper::toResponse).toList(),
                order.getAttempts().stream().map(OrderMapper::toResponse).toList(),
                order.getItems().stream().map(i -> new LineResponse(i.getProductId(), i.getQuantity())).toList());
    }

    public static OrderItemResponse toResponse(OrderItem i) {
        return new OrderItemResponse(i.getId(), i.getProductId(), i.getVariantSku(), i.getQuantity(),
                i.getSupplierPrice(), i.getSellingPrice());
    }

    public static AttemptResponse toResponse(ConfirmationAttempt a) {
        return new AttemptResponse(a.getId(), a.getAgentId(), a.getOutcome(), a.getAttemptedAt());
    }

    public static HistoryResponse toResponse(OrderStatusHistory h) {
        return new HistoryResponse(h.getFromStatus(), h.getToStatus(), h.getChangedBy(), h.getChangedAt());
    }
}
