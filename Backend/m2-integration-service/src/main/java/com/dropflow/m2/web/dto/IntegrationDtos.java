package com.dropflow.m2.web.dto;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import com.dropflow.m2.domain.ImportedOrder;
import com.dropflow.m2.domain.IntegrationLog;
import com.dropflow.m2.domain.LogType;
import com.dropflow.m2.domain.Platform;
import com.dropflow.m2.domain.RawOrderStatus;
import com.dropflow.m2.domain.Shop;
import com.dropflow.m2.service.OrderQueryService;
import com.fasterxml.jackson.databind.JsonNode;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/** Contrats d'échange REST de integration-service (records immuables). */
public final class IntegrationDtos {

    private static final String DOMAIN = "^[a-zA-Z0-9.-]+\\.[a-zA-Z]{2,}$";
    private static final String DOMAIN_MESSAGE = "doit être un nom de domaine, ex. ma-boutique.myshopify.com";

    private IntegrationDtos() {
    }

    public record ConnectShopRequest(
            @NotBlank @Size(max = 120) @Schema(example = "DropFlow Tunis") String name,
            @NotNull @Schema(example = "SHOPIFY") Platform platform,
            @NotBlank @Pattern(regexp = DOMAIN, message = DOMAIN_MESSAGE)
            @Schema(example = "dropflow-tunis.myshopify.com") String domain) {
    }

    public record UpdateShopRequest(
            @NotBlank @Size(max = 120) @Schema(example = "DropFlow Tunis") String name,
            @NotBlank @Pattern(regexp = DOMAIN, message = DOMAIN_MESSAGE)
            @Schema(example = "dropflow-tunis.myshopify.com") String domain) {
    }

    public record ShopDto(UUID id, String name, Platform platform, String domain, boolean active,
                          String webhookUrl, String signatureHeader, Instant createdAt) {

        public static ShopDto of(Shop shop, String webhookUrl, String signatureHeader) {
            return new ShopDto(shop.getId(), shop.getName(), shop.getPlatform(), shop.getDomain(), shop.isActive(),
                    webhookUrl, signatureHeader, shop.getCreatedAt());
        }
    }

    /** Réponse à la connexion : le secret n'est montré qu'une seule fois, à coller dans l'admin de la boutique. */
    public record ShopConnectedDto(ShopDto shop, String webhookSecret) {
    }

    public record ShopStatusRequest(@NotNull Boolean active) {
    }

    public record WebhookAckDto(UUID rawOrderId, String externalOrderId, RawOrderStatus status, boolean duplicate) {
    }

    public record SyncResultDto(UUID shopId, int replayed) {
    }

    public record OrderLineDto(String sku, String title, int quantity, BigDecimal unitPrice) {
    }

    public record NormalizedOrderDto(String customerName, String customerPhone, String customerEmail,
                                     String shippingAddress, String shippingCity, String currency,
                                     BigDecimal totalAmount, boolean cashOnDelivery, List<OrderLineDto> lines,
                                     Instant importedAt) {

        public static NormalizedOrderDto of(ImportedOrder o) {
            return new NormalizedOrderDto(o.getCustomerName(), o.getCustomerPhone(), o.getCustomerEmail(),
                    o.getShippingAddress(), o.getShippingCity(), o.getCurrency(), o.getTotalAmount(), o.isCashOnDelivery(),
                    o.getLines().stream().map(l -> new OrderLineDto(l.getSku(), l.getTitle(), l.getQuantity(), l.getUnitPrice())).toList(),
                    o.getImportedAt());
        }
    }

    public record ReceivedOrderDto(UUID id, UUID shopId, String externalOrderId, RawOrderStatus status, String failureReason,
                                   int attempts, Instant receivedAt, Instant processedAt, NormalizedOrderDto normalized) {

        public static ReceivedOrderDto of(OrderQueryService.OrderView view) {
            var raw = view.raw();
            return new ReceivedOrderDto(raw.getId(), raw.getShop().getId(), raw.getExternalOrderId(), raw.getStatus(),
                    raw.getFailureReason(), raw.getAttempts(), raw.getReceivedAt(), raw.getProcessedAt(),
                    view.imported().map(NormalizedOrderDto::of).orElse(null));
        }
    }

    /** Détail avec le payload brut tel que reçu de la plateforme (stocké en JSONB). */
    public record ReceivedOrderDetailDto(ReceivedOrderDto order, JsonNode rawPayload) {
    }

    public record LogDto(Instant createdAt, LogType type, UUID shopId, UUID rawOrderId, String message) {

        public static LogDto of(IntegrationLog log) {
            return new LogDto(log.getCreatedAt(), log.getType(), log.getShopId(), log.getRawOrderId(), log.getMessage());
        }
    }
}
