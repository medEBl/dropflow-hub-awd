package com.dropwear.m1.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import com.dropwear.m1.domain.Product;
import com.dropwear.m1.domain.ProductStatus;
import com.dropwear.m1.domain.ProductVariant;
import com.dropwear.m1.messaging.EventPublishException;
import com.dropwear.m1.messaging.StockEventPublisher;
import com.dropwear.m1.messaging.event.StockLowAlertEvent;
import com.dropwear.m1.repository.ProductStockStore;

/** STOCK_LOW_ALERT : émis au franchissement du seuil (transition), jamais à chaque mise à jour. */
class LowStockServiceTest {

    private final ProductStockStore store = mock(ProductStockStore.class);
    private final StockEventPublisher publisher = mock(StockEventPublisher.class);
    private LowStockService service;

    @BeforeEach
    void setUp() {
        service = new LowStockService(store, publisher);
    }

    private static Product product(ProductStatus status, int available, int threshold, boolean alerted) {
        ProductVariant v = new ProductVariant();
        v.setSku("WATCH-BLK-PRO");
        v.setAvailableStock(available);
        v.setPhysicalStock(available);
        v.setLowStockThreshold(threshold);
        v.setLowStockAlerted(alerted);
        Product p = new Product();
        p.setId("prd_901");
        p.setSupplierId("sup_1");
        p.setStatus(status);
        p.setVariants(List.of(v));
        return p;
    }

    @Test
    void alertIsPublishedWhenStockCrossesTheThreshold() {
        when(store.armLowStockFlag("prd_901", "WATCH-BLK-PRO", 10)).thenReturn(true);

        service.evaluate(product(ProductStatus.ACTIVE, 8, 10, false), "WATCH-BLK-PRO");

        ArgumentCaptor<StockLowAlertEvent> captor = ArgumentCaptor.forClass(StockLowAlertEvent.class);
        verify(publisher).publishStockLowAlert(captor.capture());
        StockLowAlertEvent event = captor.getValue();
        assertThat(event.event()).isEqualTo("STOCK_LOW_ALERT");
        assertThat(event.source()).isEqualTo("M1");
        assertThat(event.productId()).isEqualTo("prd_901");
        assertThat(event.remainingSharedStock()).isEqualTo(8);
        assertThat(event.eventId()).startsWith("evt_");
        assertThat(event.timestamp()).isNotNull();
    }

    @Test
    void noRepeatedAlertWhileStockStaysLow() {
        service.evaluate(product(ProductStatus.ACTIVE, 5, 10, true), "WATCH-BLK-PRO");

        verify(publisher, never()).publishStockLowAlert(any());
        verify(store, never()).armLowStockFlag(anyString(), anyString(), anyInt());
    }

    @Test
    void concurrentOperationThatLostTheFlagRaceDoesNotPublishASecondAlert() {
        when(store.armLowStockFlag(anyString(), anyString(), anyInt())).thenReturn(false);

        service.evaluate(product(ProductStatus.ACTIVE, 8, 10, false), "WATCH-BLK-PRO");

        verify(publisher, never()).publishStockLowAlert(any());
    }

    @Test
    void flagIsRearmedWhenStockGoesBackAboveTheThreshold() {
        service.evaluate(product(ProductStatus.ACTIVE, 50, 10, true), "WATCH-BLK-PRO");

        verify(store).disarmLowStockFlag("prd_901", "WATCH-BLK-PRO", 10);
        verify(publisher, never()).publishStockLowAlert(any());
    }

    @Test
    void failedPublicationResetsTheFlagSoTheAlertIsNotLostSilently() {
        when(store.armLowStockFlag(anyString(), anyString(), anyInt())).thenReturn(true);
        doThrow(new EventPublishException("broker indisponible")).when(publisher).publishStockLowAlert(any());

        service.evaluate(product(ProductStatus.ACTIVE, 3, 10, false), "WATCH-BLK-PRO");

        verify(store).resetLowStockFlag(eq("prd_901"), eq("WATCH-BLK-PRO"));
    }

    @Test
    void inactiveProductsNeverAlert() {
        service.evaluate(product(ProductStatus.DRAFT, 1, 10, false), "WATCH-BLK-PRO");
        verify(publisher, never()).publishStockLowAlert(any());
    }
}
