package com.dropwear.m1.service;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import com.dropwear.m1.config.M1Properties;
import com.dropwear.m1.domain.MovementType;
import com.dropwear.m1.domain.Product;
import com.dropwear.m1.domain.ProductVariant;
import com.dropwear.m1.domain.ReservationStatus;
import com.dropwear.m1.domain.StockDeduction;
import com.dropwear.m1.domain.StockReservation;
import com.dropwear.m1.exception.BadRequestException;
import com.dropwear.m1.exception.ConflictException;
import com.dropwear.m1.exception.InsufficientStockException;
import com.dropwear.m1.exception.NotFoundException;
import com.dropwear.m1.repository.DeductionStore;
import com.dropwear.m1.repository.ProductRepository;
import com.dropwear.m1.repository.ProductStockStore;
import com.dropwear.m1.repository.ReservationStore;
import com.dropwear.m1.repository.StockDeductionRepository;
import com.dropwear.m1.repository.StockReservationRepository;
import com.dropwear.m1.security.Actor;
import com.dropwear.m1.web.dto.StockDtos.DeductRequest;
import com.dropwear.m1.web.dto.StockDtos.DeductResponse;

/**
 * Sortie définitive de stock après confirmation d'une commande (appelée par M3 via {@code PUT /deduct}).
 *
 * <p>Idempotence : l'identifiant {@code ded:productId:sku:orderId} est une clé primaire unique ; la déduction d'une même
 * commande ne s'applique qu'une fois, un rejeu renvoie le résultat enregistré ({@code duplicate=true}).
 *
 * <p>Source de la déduction : (1) la réservation indiquée, sinon (2) la plus ancienne réservation active du marchand
 * ayant assez de quota, sinon (3) le stock partagé disponible. Tout est conditionnel et atomique côté MongoDB.
 */
@Service
public class DeductionService {

    private static final Logger log = LoggerFactory.getLogger(DeductionService.class);

    private final ProductRepository productRepository;
    private final ProductStockStore stockStore;
    private final ReservationStore reservationStore;
    private final StockReservationRepository reservationRepository;
    private final DeductionStore deductionStore;
    private final StockDeductionRepository deductionRepository;
    private final MovementRecorder movements;
    private final LowStockService lowStockService;
    private final M1Properties properties;

    public DeductionService(ProductRepository productRepository, ProductStockStore stockStore,
                            ReservationStore reservationStore, StockReservationRepository reservationRepository,
                            DeductionStore deductionStore, StockDeductionRepository deductionRepository,
                            MovementRecorder movements, LowStockService lowStockService, M1Properties properties) {
        this.productRepository = productRepository;
        this.stockStore = stockStore;
        this.reservationStore = reservationStore;
        this.reservationRepository = reservationRepository;
        this.deductionStore = deductionStore;
        this.deductionRepository = deductionRepository;
        this.movements = movements;
        this.lowStockService = lowStockService;
        this.properties = properties;
    }

    public DeductResponse deduct(Actor actor, String productId, DeductRequest request) {
        String sku = ProductService.normalizeSku(request.variantSku());
        int qty = request.quantity();
        String orderId = request.orderId().trim();
        String merchantId = blankToNull(request.merchantId());
        String reservationId = blankToNull(request.reservationId());

        Product product = productRepository.findById(productId).orElseThrow(() -> NotFoundException.product(productId));
        product.findVariant(sku).orElseThrow(() -> NotFoundException.sku(sku));

        StockDeduction pending = new StockDeduction();
        pending.setId(DeductionStore.idFor(productId, sku, orderId));
        pending.setOrderId(orderId);
        pending.setProductId(productId);
        pending.setVariantSku(sku);
        pending.setMerchantId(merchantId);
        pending.setQuantity(qty);

        DeductionStore.Claim claim = deductionStore.claim(pending, properties.getIdempotency().getLease());
        if (claim instanceof DeductionStore.Existing existing) {
            StockDeduction d = existing.deduction();
            if (d.getStatus() == StockDeduction.Status.REVERSED) {
                throw new ConflictException("ORDER_ALREADY_REVERSED",
                        "La déduction de la commande " + orderId + " a été annulée (commande annulée)");
            }
            if (d.getQuantity() != qty) {
                throw new ConflictException("DEDUCTION_QUANTITY_MISMATCH", "La commande " + orderId
                        + " a déjà été déduite avec une autre quantité (" + d.getQuantity() + ")");
            }
            log.info("event=deduction_replayed orderId={} productId={} sku={} qty={}", orderId, productId, sku, qty);
            Product current = productRepository.findById(productId).orElseThrow(() -> NotFoundException.product(productId));
            return response(current, sku, orderId, qty, d.getSource(), d.getReservationId(), true);
        }
        if (claim instanceof DeductionStore.InProgress) {
            throw new ConflictException("DEDUCTION_IN_PROGRESS", "La déduction de la commande " + orderId + " est déjà en cours");
        }

        try {
            AppliedDeduction applied = apply(productId, sku, qty, merchantId, reservationId);
            deductionStore.markApplied(pending.getId(), applied.source(), applied.reservationId());
            movements.record(productId, sku, MovementType.DEDUCTION, qty, applied.reservationId(), orderId, merchantId, actor);
            lowStockService.evaluate(applied.product(), sku);
            log.info("event=stock_deducted orderId={} productId={} sku={} qty={} source={} reservationId={}", orderId,
                    productId, sku, qty, applied.source(), applied.reservationId());
            return response(applied.product(), sku, orderId, qty, applied.source(), applied.reservationId(), false);
        } catch (RuntimeException failure) {
            deductionStore.abandon(pending.getId());
            throw failure;
        }
    }

    private record AppliedDeduction(Product product, StockDeduction.Source source, String reservationId) {
    }

    private AppliedDeduction apply(String productId, String sku, int qty, String merchantId, String reservationId) {
        if (reservationId != null) {
            Product product = consumeFromReservation(reservationId, productId, sku, merchantId, qty);
            return new AppliedDeduction(product, StockDeduction.Source.RESERVATION, reservationId);
        }
        if (merchantId != null) {
            Instant now = Instant.now();
            List<StockReservation> candidates = reservationRepository
                    .findByMerchantIdAndProductIdAndVariantSkuAndStatusOrderByExpiresAtAsc(merchantId, productId, sku, ReservationStatus.ACTIVE);
            for (StockReservation candidate : candidates) {
                if (candidate.getRemainingQty() < qty || !candidate.getExpiresAt().isAfter(now)) {
                    continue;
                }
                try {
                    Product product = consumeFromReservation(candidate.getId(), productId, sku, merchantId, qty);
                    return new AppliedDeduction(product, StockDeduction.Source.RESERVATION, candidate.getId());
                } catch (ConflictException raced) {
                    // consommée / expirée entre-temps par une requête concurrente : on essaie la suivante
                    log.debug("event=reservation_candidate_skipped reservationId={} reason={}", candidate.getId(), raced.getCode());
                }
            }
        }
        Optional<Product> updated = stockStore.deductAvailable(productId, sku, qty);
        if (updated.isEmpty()) {
            int available = productRepository.findById(productId).flatMap(p -> p.findVariant(sku))
                    .map(ProductVariant::getAvailableStock).orElse(0);
            throw new InsufficientStockException(sku, qty, available);
        }
        return new AppliedDeduction(updated.get(), StockDeduction.Source.SHARED_STOCK, null);
    }

    private Product consumeFromReservation(String reservationId, String productId, String sku, String merchantId, int qty) {
        Instant now = Instant.now();
        Optional<StockReservation> after = reservationStore.consume(reservationId, productId, sku, merchantId, qty, now);
        if (after.isEmpty()) {
            throw diagnoseConsumeFailure(reservationId, productId, sku, merchantId, qty, now);
        }
        Optional<Product> updated = stockStore.consumeReserved(productId, sku, qty);
        if (updated.isEmpty()) {
            reservationStore.unconsume(reservationId, qty);
            log.error("event=stock_counters_inconsistent reservationId={} productId={} sku={} qty={}", reservationId, productId, sku, qty);
            throw new IllegalStateException("Compteurs de stock incohérents pour le SKU " + sku);
        }
        if (after.get().getRemainingQty() == 0) {
            reservationStore.markConsumedIfEmpty(reservationId, now);
        }
        return updated.get();
    }

    private RuntimeException diagnoseConsumeFailure(String reservationId, String productId, String sku, String merchantId,
                                                     int qty, Instant now) {
        StockReservation r = reservationStore.findById(reservationId).orElse(null);
        if (r == null) {
            return NotFoundException.reservation(reservationId);
        }
        if (!r.getProductId().equals(productId) || !r.getVariantSku().equals(sku)) {
            return new BadRequestException("RESERVATION_MISMATCH", "La réservation " + reservationId + " ne concerne pas ce produit / SKU");
        }
        if (merchantId != null && !merchantId.equals(r.getMerchantId())) {
            return new BadRequestException("RESERVATION_MERCHANT_MISMATCH", "La réservation " + reservationId + " appartient à un autre marchand");
        }
        if (r.getStatus() != ReservationStatus.ACTIVE) {
            return new ConflictException("RESERVATION_NOT_ACTIVE", "La réservation " + reservationId + " n'est plus active (" + r.getStatus() + ")");
        }
        if (!r.getExpiresAt().isAfter(now)) {
            return new ConflictException("RESERVATION_EXPIRED", "La réservation " + reservationId + " a expiré le " + r.getExpiresAt());
        }
        return new InsufficientStockException(sku, qty, r.getRemainingQty());
    }

    // ---------------------------------------------------------------------------------------------- annulation de commande

    /** Réintègre au stock partagé toutes les déductions APPLIED de la commande (idempotent : une seule réintégration gagne). */
    public int reverseOrder(String orderId, Actor actor) {
        int reversed = 0;
        for (StockDeduction deduction : deductionRepository.findByOrderIdAndStatus(orderId, StockDeduction.Status.APPLIED)) {
            if (!deductionStore.markReversed(deduction.getId())) {
                continue; // un autre traitement l'a déjà réintégrée
            }
            Optional<Product> updated = stockStore.addStock(deduction.getProductId(), deduction.getVariantSku(), deduction.getQuantity());
            if (updated.isEmpty()) {
                log.error("event=deduction_reversal_failed deductionId={} reason=sku_not_found", deduction.getId());
                continue;
            }
            movements.record(deduction.getProductId(), deduction.getVariantSku(), MovementType.DEDUCTION_REVERSAL,
                    deduction.getQuantity(), deduction.getReservationId(), orderId, deduction.getMerchantId(), actor);
            lowStockService.evaluate(updated.get(), deduction.getVariantSku());
            reversed++;
        }
        return reversed;
    }

    private DeductResponse response(Product product, String sku, String orderId, int qty, StockDeduction.Source source,
                                    String reservationId, boolean duplicate) {
        ProductVariant v = product.findVariant(sku).orElseThrow(() -> NotFoundException.sku(sku));
        return new DeductResponse(product.getId(), sku, orderId, qty, source == null ? null : source.name(), reservationId,
                duplicate, v.getPhysicalStock(), v.getReservedStock(), v.getAvailableStock());
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }
}
