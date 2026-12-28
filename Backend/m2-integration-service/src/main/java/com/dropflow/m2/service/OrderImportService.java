package com.dropflow.m2.service;

import java.io.IOException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Collectors;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

import com.dropflow.m2.adapter.PlatformAdapters;
import com.dropflow.m2.client.ProductStockClient;
import com.dropflow.m2.client.ProductStockClient.SkuLookup;
import com.dropflow.m2.domain.CatalogMatch;
import com.dropflow.m2.domain.ImportedOrder;
import com.dropflow.m2.domain.LogType;
import com.dropflow.m2.domain.NormalizedOrder;
import com.dropflow.m2.domain.Platform;
import com.dropflow.m2.domain.RawOrder;
import com.dropflow.m2.domain.RawOrderStatus;
import com.dropflow.m2.messaging.EventPublisher;
import com.dropflow.m2.messaging.event.M2Events;
import com.dropflow.m2.repository.ImportedOrderRepository;
import com.dropflow.m2.repository.RawOrderRepository;
import com.fasterxml.jackson.databind.ObjectMapper;

/**
 * Import d'une commande reçue par webhook :
 * normaliser (adaptateur de la plateforme) → vérifier chaque SKU auprès de M1 (OpenFeign, GET /api/products/sku/{sku})
 * → IMPORTED + EXTERNAL_ORDER_IMPORTED pour M3, ou REJECTED + WEBHOOK_SYNC_FAILED.
 *
 * M2 ne réserve ni ne décrémente le stock : c'est M3 qui le fait après confirmation téléphonique (PUT /deduct).
 * La vérification du stock disponible évite seulement d'importer une commande impossible à servir.
 * Les appels à M1 se font hors transaction : on ne garde pas une connexion à la base ouverte pendant l'attente.
 */
@Service
public class OrderImportService {

    private static final Logger log = LoggerFactory.getLogger(OrderImportService.class);

    private record Snapshot(UUID rawOrderId, UUID shopId, String merchantId, Platform platform, String externalOrderId,
                            String payload) {
    }

    private final RawOrderRepository rawOrderRepository;
    private final ImportedOrderRepository importedOrderRepository;
    private final PlatformAdapters adapters;
    private final ProductStockClient productStockClient;
    private final EventPublisher publisher;
    private final IntegrationLogService logService;
    private final ObjectMapper objectMapper;
    private final TransactionTemplate transaction;

    public OrderImportService(RawOrderRepository rawOrderRepository, ImportedOrderRepository importedOrderRepository,
                              PlatformAdapters adapters, ProductStockClient productStockClient, EventPublisher publisher,
                              IntegrationLogService logService, ObjectMapper objectMapper, TransactionTemplate transaction) {
        this.rawOrderRepository = rawOrderRepository;
        this.importedOrderRepository = importedOrderRepository;
        this.adapters = adapters;
        this.productStockClient = productStockClient;
        this.publisher = publisher;
        this.logService = logService;
        this.objectMapper = objectMapper;
        this.transaction = transaction;
    }

    public void process(UUID rawOrderId) {
        Snapshot snapshot = transaction.execute(status -> startAttempt(rawOrderId));
        if (snapshot == null) {
            return;
        }

        NormalizedOrder order = normalize(snapshot);
        String shapeProblem = checkShape(order);
        if (shapeProblem != null) {
            reject(snapshot, shapeProblem);
            return;
        }

        // M1 normalise les SKU en majuscules : on fait de même pour regrouper les lignes d'un même SKU.
        Map<String, Integer> quantityBySku = order.lines().stream().collect(Collectors.toMap(
                line -> line.sku().toUpperCase(Locale.ROOT), NormalizedOrder.Line::quantity, Integer::sum, LinkedHashMap::new));

        // Appels synchrones à M1 ; ProductServiceUnavailableException remonte au listener → retry puis quarantaine.
        Map<String, Optional<SkuLookup>> lookups = new LinkedHashMap<>();
        quantityBySku.keySet().forEach(sku -> lookups.put(sku, productStockClient.findBySku(sku)));

        List<String> problems = new ArrayList<>();
        quantityBySku.forEach((sku, quantity) -> {
            Optional<SkuLookup> lookup = lookups.get(sku);
            if (lookup.isEmpty()) {
                problems.add("SKU inconnu de M1 : " + sku);
            } else if (!lookup.get().sellable()) {
                problems.add("SKU non commercialisable (" + lookup.get().productStatus()
                        + (lookup.get().variantActive() ? "" : ", variante inactive") + ") : " + sku);
            } else if (lookup.get().availableStock() < quantity) {
                problems.add("Stock insuffisant pour " + sku + " : demandé " + quantity + ", disponible " + lookup.get().availableStock());
            }
        });

        if (!problems.isEmpty()) {
            reject(snapshot, String.join(" ; ", problems));
            return;
        }
        Map<String, CatalogMatch> catalog = new LinkedHashMap<>();
        lookups.forEach((sku, lookup) -> catalog.put(sku, new CatalogMatch(lookup.get().productId(), lookup.get().supplierId())));
        importOrder(snapshot, uppercaseSkus(order), catalog);
    }

    /** Appelé par QuarantineRecoverer après 3 essais en échec. */
    public void quarantine(UUID rawOrderId, String reason) {
        RawOrder rawOrder = transaction.execute(status -> {
            RawOrder raw = rawOrderRepository.findById(rawOrderId).orElse(null);
            if (raw == null || raw.getStatus() == RawOrderStatus.IMPORTED || raw.getStatus() == RawOrderStatus.REJECTED) {
                return null;
            }
            raw.markQuarantined(reason);
            raw.getShop().getId();
            return raw;
        });
        if (rawOrder == null) {
            return;
        }
        UUID shopId = rawOrder.getShop().getId();
        logService.log(shopId, rawOrderId, LogType.ORDER_QUARANTINED, reason);
        publisher.syncFailed(M2Events.WebhookSyncFailed.of(rawOrderId, shopId, rawOrder.getExternalOrderId(),
                RawOrderStatus.QUARANTINED.name(), reason));
    }

    /** Synchronisation : rejoue les commandes en quarantaine d'une boutique (une fois M1 revenu). */
    public int replayQuarantined(UUID shopId) {
        List<M2Events.WebhookReceived> replays = transaction.execute(status ->
                rawOrderRepository.findByShopIdAndStatus(shopId, RawOrderStatus.QUARANTINED).stream()
                        .map(raw -> M2Events.WebhookReceived.of(raw.getId(), shopId, raw.getShop().getPlatform().name(),
                                raw.getExternalOrderId()))
                        .toList());
        replays.forEach(publisher::webhookReceived);
        logService.log(shopId, null, LogType.SYNC_REQUESTED, replays.size() + " commande(s) en quarantaine rejouée(s)");
        return replays.size();
    }

    private Snapshot startAttempt(UUID rawOrderId) {
        RawOrder raw = rawOrderRepository.findById(rawOrderId).orElse(null);
        if (raw == null) {
            log.warn("event=webhook_missing rawOrderId={} (message ignoré)", rawOrderId);
            return null;
        }
        if (raw.getStatus() == RawOrderStatus.IMPORTED || raw.getStatus() == RawOrderStatus.REJECTED) {
            log.info("event=webhook_already_processed rawOrderId={} status={} (consommateur idempotent)", rawOrderId, raw.getStatus());
            return null;
        }
        raw.incrementAttempts();
        return new Snapshot(raw.getId(), raw.getShop().getId(), raw.getShop().getMerchantId(), raw.getShop().getPlatform(),
                raw.getExternalOrderId(), raw.getPayload());
    }

    private NormalizedOrder normalize(Snapshot snapshot) {
        try {
            return adapters.forPlatform(snapshot.platform()).normalize(objectMapper.readTree(snapshot.payload()));
        } catch (IOException e) {
            throw new IllegalStateException("Payload stocké illisible pour " + snapshot.rawOrderId(), e);
        }
    }

    private static String checkShape(NormalizedOrder order) {
        if (order.lines().isEmpty()) {
            return "Commande sans article";
        }
        for (NormalizedOrder.Line line : order.lines()) {
            if (line.sku() == null) {
                return "Article sans SKU : " + (line.title() != null ? line.title() : "sans titre");
            }
            if (line.quantity() <= 0) {
                return "Quantité invalide pour " + line.sku();
            }
        }
        return null;
    }

    private static NormalizedOrder uppercaseSkus(NormalizedOrder order) {
        return new NormalizedOrder(order.externalOrderId(), order.customerName(), order.customerPhone(),
                order.customerEmail(), order.shippingAddress(), order.shippingCity(), order.currency(), order.totalAmount(),
                order.cashOnDelivery(), order.lines().stream()
                        .map(l -> new NormalizedOrder.Line(l.sku().toUpperCase(Locale.ROOT), l.title(), l.quantity(), l.unitPrice()))
                        .toList());
    }

    private void importOrder(Snapshot snapshot, NormalizedOrder order, Map<String, CatalogMatch> catalog) {
        transaction.executeWithoutResult(status -> {
            RawOrder raw = rawOrderRepository.findById(snapshot.rawOrderId()).orElseThrow();
            importedOrderRepository.save(new ImportedOrder(raw.getId(), snapshot.shopId(), order, catalog));
            raw.markImported();
        });
        logService.log(snapshot.shopId(), snapshot.rawOrderId(), LogType.ORDER_IMPORTED,
                order.lines().size() + " article(s), total " + order.totalAmount() + " " + order.currency());
        publisher.externalOrderImported(toEvent(snapshot, order, catalog));
    }

    private void reject(Snapshot snapshot, String reason) {
        transaction.executeWithoutResult(status ->
                rawOrderRepository.findById(snapshot.rawOrderId()).orElseThrow().markRejected(reason));
        logService.log(snapshot.shopId(), snapshot.rawOrderId(), LogType.ORDER_REJECTED, reason);
        publisher.syncFailed(M2Events.WebhookSyncFailed.of(snapshot.rawOrderId(), snapshot.shopId(),
                snapshot.externalOrderId(), RawOrderStatus.REJECTED.name(), reason));
    }

    private static M2Events.ExternalOrderImported toEvent(Snapshot snapshot, NormalizedOrder order, Map<String, CatalogMatch> catalog) {
        return new M2Events.ExternalOrderImported(
                M2Events.newEventId(), M2Events.EXTERNAL_ORDER_IMPORTED, M2Events.SOURCE,
                snapshot.rawOrderId().toString(), snapshot.shopId().toString(), snapshot.merchantId(),
                snapshot.platform().name(),
                order.externalOrderId(), order.customerName(), order.customerPhone(), order.customerEmail(),
                order.shippingAddress(), order.shippingCity(), order.currency(), order.totalAmount(), order.cashOnDelivery(),
                order.lines().stream().map(l -> new M2Events.ExternalOrderImported.Line(l.sku(),
                        catalog.get(l.sku()).productId(), catalog.get(l.sku()).supplierId(), l.title(), l.quantity(), l.unitPrice()))
                        .toList(),
                java.time.Instant.now().truncatedTo(java.time.temporal.ChronoUnit.SECONDS),
                M2Events.correlationOf(snapshot.rawOrderId()));
    }
}
