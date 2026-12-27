package com.dropflow.m2.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.support.TransactionCallback;
import org.springframework.transaction.support.TransactionTemplate;

import com.dropflow.m2.adapter.PlatformAdapters;
import com.dropflow.m2.adapter.ShopifyAdapter;
import com.dropflow.m2.adapter.WooCommerceAdapter;
import com.dropflow.m2.client.ProductServiceUnavailableException;
import com.dropflow.m2.client.ProductStockClient;
import com.dropflow.m2.client.ProductStockClient.SkuLookup;
import com.dropflow.m2.domain.ImportedOrder;
import com.dropflow.m2.domain.Platform;
import com.dropflow.m2.domain.RawOrder;
import com.dropflow.m2.domain.RawOrderStatus;
import com.dropflow.m2.domain.Shop;
import com.dropflow.m2.messaging.EventPublisher;
import com.dropflow.m2.messaging.event.M2Events;
import com.dropflow.m2.repository.ImportedOrderRepository;
import com.dropflow.m2.repository.RawOrderRepository;
import com.fasterxml.jackson.databind.ObjectMapper;

class OrderImportServiceTest {

    private final RawOrderRepository rawOrders = mock(RawOrderRepository.class);
    private final ImportedOrderRepository importedOrders = mock(ImportedOrderRepository.class);
    private final ProductStockClient m1 = mock(ProductStockClient.class);
    private final EventPublisher publisher = mock(EventPublisher.class);
    private final IntegrationLogService logs = mock(IntegrationLogService.class);

    /** Exécute directement le callback : pas de vraie transaction dans un test unitaire. */
    private final TransactionTemplate noTransaction = new TransactionTemplate() {
        @Override
        public <T> T execute(TransactionCallback<T> action) {
            return action.doInTransaction(null);
        }
    };

    private OrderImportService service;
    private RawOrder raw;

    @BeforeEach
    void setUp() throws Exception {
        service = new OrderImportService(rawOrders, importedOrders,
                new PlatformAdapters(List.of(new ShopifyAdapter(), new WooCommerceAdapter())),
                m1, publisher, logs, new ObjectMapper(), noTransaction);

        Shop shop = new Shop("Dropflow Tunis", Platform.SHOPIFY, "dropflow-tunis.myshopify.com", "secret", "merchant-1");
        ReflectionTestUtils.setField(shop, "id", UUID.randomUUID());
        raw = new RawOrder(shop, "5847291038742", Files.readString(Path.of("demo/shopify-order.json")));
        ReflectionTestUtils.setField(raw, "id", UUID.randomUUID());
        when(rawOrders.findById(raw.getId())).thenReturn(Optional.of(raw));
    }

    private static Optional<SkuLookup> m1Sku(String sku, String productId, int available) {
        return Optional.of(new SkuLookup(productId, sku, "Produit " + sku, "sup_1", "ACTIVE", true,
                new BigDecimal("20.000"), "TND", available));
    }

    @Test
    void importsWhenM1KnowsEverySkuAndHasStock() {
        when(m1.findBySku("DW-TSHIRT-NOIR-M")).thenReturn(m1Sku("DW-TSHIRT-NOIR-M", "prd_tshirt", 25));
        when(m1.findBySku("DW-HOODIE-GRIS-L")).thenReturn(m1Sku("DW-HOODIE-GRIS-L", "prd_hoodie", 10));

        service.process(raw.getId());

        assertThat(raw.getStatus()).isEqualTo(RawOrderStatus.IMPORTED);
        verify(importedOrders).save(any(ImportedOrder.class));
        ArgumentCaptor<M2Events.ExternalOrderImported> event = ArgumentCaptor.forClass(M2Events.ExternalOrderImported.class);
        verify(publisher).externalOrderImported(event.capture());
        assertThat(event.getValue().event()).isEqualTo("EXTERNAL_ORDER_IMPORTED");
        assertThat(event.getValue().source()).isEqualTo("M2");
        assertThat(event.getValue().eventId()).startsWith("evt_");
        assertThat(event.getValue().importedOrderId()).isEqualTo(raw.getId().toString());
        assertThat(event.getValue().shopId()).isEqualTo(raw.getShop().getId().toString());
        assertThat(event.getValue().merchantId()).isEqualTo("merchant-1");
        assertThat(event.getValue().lines()).extracting(M2Events.ExternalOrderImported.Line::productId)
                .containsExactly("prd_tshirt", "prd_hoodie");   // M3 en a besoin pour PUT /api/products/{id}/deduct
        assertThat(event.getValue().cashOnDelivery()).isTrue();
    }

    @Test
    void rejectsWhenStockIsInsufficientAndAlertsM7() {
        when(m1.findBySku("DW-TSHIRT-NOIR-M")).thenReturn(m1Sku("DW-TSHIRT-NOIR-M", "prd_tshirt", 1));
        when(m1.findBySku("DW-HOODIE-GRIS-L")).thenReturn(m1Sku("DW-HOODIE-GRIS-L", "prd_hoodie", 10));

        service.process(raw.getId());

        assertThat(raw.getStatus()).isEqualTo(RawOrderStatus.REJECTED);
        assertThat(raw.getFailureReason()).contains("Stock insuffisant pour DW-TSHIRT-NOIR-M : demandé 2, disponible 1");
        verify(publisher, never()).externalOrderImported(any());
        verify(publisher).syncFailed(any(M2Events.WebhookSyncFailed.class));
    }

    @Test
    void rejectsASkuUnknownToM1() {
        when(m1.findBySku("DW-TSHIRT-NOIR-M")).thenReturn(m1Sku("DW-TSHIRT-NOIR-M", "prd_tshirt", 25));
        when(m1.findBySku("DW-HOODIE-GRIS-L")).thenReturn(Optional.empty());

        service.process(raw.getId());

        assertThat(raw.getStatus()).isEqualTo(RawOrderStatus.REJECTED);
        assertThat(raw.getFailureReason()).isEqualTo("SKU inconnu de M1 : DW-HOODIE-GRIS-L");
    }

    @Test
    void rejectsAnArchivedProduct() {
        when(m1.findBySku("DW-TSHIRT-NOIR-M")).thenReturn(m1Sku("DW-TSHIRT-NOIR-M", "prd_tshirt", 25));
        when(m1.findBySku("DW-HOODIE-GRIS-L")).thenReturn(Optional.of(new SkuLookup("prd_hoodie", "DW-HOODIE-GRIS-L",
                "Hoodie", "sup_1", "ARCHIVED", true, BigDecimal.TEN, "TND", 10)));

        service.process(raw.getId());

        assertThat(raw.getStatus()).isEqualTo(RawOrderStatus.REJECTED);
        assertThat(raw.getFailureReason()).isEqualTo("SKU non commercialisable (ARCHIVED) : DW-HOODIE-GRIS-L");
    }

    @Test
    void letsTheMessageBeRetriedWhenM1IsDown() {
        when(m1.findBySku(anyString())).thenThrow(new ProductServiceUnavailableException("m1-product-service indisponible", null));

        assertThatThrownBy(() -> service.process(raw.getId())).isInstanceOf(ProductServiceUnavailableException.class);

        assertThat(raw.getStatus()).isEqualTo(RawOrderStatus.RECEIVED);
        assertThat(raw.getAttempts()).isEqualTo(1);
        verify(publisher, never()).externalOrderImported(any());
    }

    @Test
    void quarantinesAfterRetriesAndAlerts() {
        service.quarantine(raw.getId(), "m1-product-service indisponible");

        assertThat(raw.getStatus()).isEqualTo(RawOrderStatus.QUARANTINED);
        ArgumentCaptor<M2Events.WebhookSyncFailed> event = ArgumentCaptor.forClass(M2Events.WebhookSyncFailed.class);
        verify(publisher).syncFailed(event.capture());
        assertThat(event.getValue().status()).isEqualTo("QUARANTINED");
        assertThat(event.getValue().reason()).isEqualTo("m1-product-service indisponible");
        assertThat(event.getValue().correlationId()).isEqualTo(M2Events.correlationOf(raw.getId()));
    }

    @Test
    void ignoresAnAlreadyImportedWebhook() {
        raw.markImported();

        service.process(raw.getId());

        verify(m1, never()).findBySku(anyString());
        verify(publisher, never()).externalOrderImported(any());
    }
}
