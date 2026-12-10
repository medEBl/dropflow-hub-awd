package com.dropwear.m1.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.stereotype.Service;

import com.dropwear.m1.domain.Product;
import com.dropwear.m1.domain.ProductStatus;
import com.dropwear.m1.domain.ProductVariant;
import com.dropwear.m1.messaging.EventPublishException;
import com.dropwear.m1.messaging.StockEventPublisher;
import com.dropwear.m1.messaging.event.StockLowAlertEvent;
import com.dropwear.m1.repository.ProductStockStore;

/**
 * Détection « stock faible » basée sur la TRANSITION : l'alerte STOCK_LOW_ALERT n'est émise qu'au franchissement
 * du seuil (stock partagé disponible &lt;= seuil alors que le drapeau est levé), pas à chaque mise à jour.
 * Le drapeau se réarme quand le stock repasse au-dessus du seuil. Le passage du drapeau est atomique :
 * des opérations concurrentes n'émettent qu'une seule alerte par franchissement.
 */
@Service
public class LowStockService {

    private static final Logger log = LoggerFactory.getLogger(LowStockService.class);

    private final ProductStockStore stockStore;
    private final StockEventPublisher publisher;

    public LowStockService(ProductStockStore stockStore, StockEventPublisher publisher) {
        this.stockStore = stockStore;
        this.publisher = publisher;
    }

    /** @param product le document produit tel que renvoyé par la dernière opération de stock */
    public void evaluate(Product product, String sku) {
        if (product == null || product.getStatus() != ProductStatus.ACTIVE) {
            return;
        }
        ProductVariant variant = product.findVariant(sku).orElse(null);
        if (variant == null) {
            return;
        }
        int available = variant.getAvailableStock();
        int threshold = variant.getLowStockThreshold();

        if (available <= threshold && !variant.isLowStockAlerted()) {
            if (stockStore.armLowStockFlag(product.getId(), sku, threshold)) {
                publishAlert(product, variant, available, threshold);
            }
        } else if (available > threshold && variant.isLowStockAlerted()) {
            stockStore.disarmLowStockFlag(product.getId(), sku, threshold);
        }
    }

    private void publishAlert(Product product, ProductVariant variant, int available, int threshold) {
        StockLowAlertEvent event = StockLowAlertEvent.of(product.getId(), variant.getSku(), product.getSupplierId(),
                available, threshold, MDC.get("correlationId"));
        try {
            publisher.publishStockLowAlert(event);
            log.info("event=stock_low_alert_sent productId={} sku={} remainingSharedStock={} threshold={} eventId={}",
                    product.getId(), variant.getSku(), available, threshold, event.eventId());
        } catch (EventPublishException failure) {
            // Pas de perte silencieuse : on réarme le drapeau pour que la prochaine opération ré-émette l'alerte.
            stockStore.resetLowStockFlag(product.getId(), variant.getSku());
            log.error("event=stock_low_alert_publish_failed productId={} sku={} eventId={} reason=\"{}\" action=flag_reset",
                    product.getId(), variant.getSku(), event.eventId(), failure.getMessage());
        }
    }
}
