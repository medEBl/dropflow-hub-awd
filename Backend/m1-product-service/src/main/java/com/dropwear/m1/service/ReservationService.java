package com.dropwear.m1.service;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import com.dropwear.m1.config.M1Properties;
import com.dropwear.m1.domain.MovementType;
import com.dropwear.m1.domain.ProcessedOperation;
import com.dropwear.m1.domain.Product;
import com.dropwear.m1.domain.ProductStatus;
import com.dropwear.m1.domain.ProductVariant;
import com.dropwear.m1.domain.ReservationStatus;
import com.dropwear.m1.domain.StockReservation;
import com.dropwear.m1.exception.BadRequestException;
import com.dropwear.m1.exception.ConflictException;
import com.dropwear.m1.exception.ForbiddenOperationException;
import com.dropwear.m1.exception.InsufficientStockException;
import com.dropwear.m1.exception.NotFoundException;
import com.dropwear.m1.repository.IdempotencyStore;
import com.dropwear.m1.repository.ProductRepository;
import com.dropwear.m1.repository.ProductStockStore;
import com.dropwear.m1.repository.ReservationStore;
import com.dropwear.m1.security.Actor;
import com.dropwear.m1.web.dto.StockDtos.ReserveRequest;

/**
 * Cycle de vie des réservations de stock d'un marchand :
 * réserver (stock partagé -&gt; quota marchand), annuler, expirer. La consommation (deduct) est dans {@link DeductionService}.
 *
 * <p>Ordre des opérations choisi pour ne JAMAIS survendre, même en cas de crash entre deux étapes atomiques :
 * réserver = décrémenter le stock puis insérer la réservation (compensation si l'insertion échoue) ;
 * libérer = fermer la réservation (transition atomique unique) puis réclamer sa quantité restante (compare-and-set)
 * puis seulement restituer le stock. Un crash au pire laisse du stock verrouillé (détectable et terminé par
 * {@link #healIncompleteReleases}), jamais du stock fantôme.
 */
@Service
public class ReservationService {

    private static final Logger log = LoggerFactory.getLogger(ReservationService.class);

    /** Résultat d'une réservation : {@code replayed} = rejeu d'une requête portant le même Idempotency-Key. */
    public record ReservationResult(StockReservation reservation, boolean replayed) {
    }

    private final ProductRepository productRepository;
    private final ProductStockStore stockStore;
    private final ReservationStore reservationStore;
    private final IdempotencyStore idempotencyStore;
    private final MovementRecorder movements;
    private final LowStockService lowStockService;
    private final M1Properties properties;

    public ReservationService(ProductRepository productRepository, ProductStockStore stockStore,
                              ReservationStore reservationStore, IdempotencyStore idempotencyStore,
                              MovementRecorder movements, LowStockService lowStockService, M1Properties properties) {
        this.productRepository = productRepository;
        this.stockStore = stockStore;
        this.reservationStore = reservationStore;
        this.idempotencyStore = idempotencyStore;
        this.movements = movements;
        this.lowStockService = lowStockService;
        this.properties = properties;
    }

    // ---------------------------------------------------------------------------------------------- réserver

    public ReservationResult reserve(Actor actor, String productId, ReserveRequest request, String idempotencyKey) {
        String merchantId = resolveMerchant(actor, request.merchantId());
        String sku = ProductService.normalizeSku(request.variantSku());
        int qty = request.reservedQty();
        int hours = request.durationHours() != null ? request.durationHours() : properties.getReservation().getDefaultDurationHours();
        if (qty > properties.getReservation().getMaxQuantity()) {
            throw new BadRequestException("QUANTITY_TOO_LARGE", "reservedQty maximum : " + properties.getReservation().getMaxQuantity());
        }
        if (hours > properties.getReservation().getMaxDurationHours()) {
            throw new BadRequestException("DURATION_TOO_LONG", "durationHours maximum : " + properties.getReservation().getMaxDurationHours());
        }

        String operationKey = null;
        if (idempotencyKey != null && !idempotencyKey.isBlank()) {
            if (idempotencyKey.length() > 128) {
                throw new BadRequestException("INVALID_IDEMPOTENCY_KEY", "Idempotency-Key : 128 caractères maximum");
            }
            operationKey = "reserve:" + merchantId + ":" + productId + ":" + idempotencyKey.trim();
            IdempotencyStore.Claim claim = idempotencyStore.claim(operationKey, ProcessedOperation.Kind.REQUEST,
                    properties.getIdempotency().getLease());
            if (claim instanceof IdempotencyStore.Completed completed) {
                StockReservation existing = reservationStore.findById(completed.result())
                        .orElseThrow(() -> NotFoundException.reservation(String.valueOf(completed.result())));
                return new ReservationResult(existing, true);
            }
            if (claim instanceof IdempotencyStore.InProgress) {
                throw new ConflictException("REQUEST_IN_PROGRESS", "Une requête avec cet Idempotency-Key est déjà en cours");
            }
        }

        StockReservation created;
        try {
            created = createReservation(actor, productId, sku, merchantId, qty, hours);
        } catch (RuntimeException failure) {
            if (operationKey != null) {
                idempotencyStore.abandon(operationKey);
            }
            throw failure;
        }
        if (operationKey != null) {
            try {
                idempotencyStore.complete(operationKey, created.getId());
            } catch (RuntimeException e) {
                log.error("event=idempotency_complete_failed key={} reservationId={} reason={}", operationKey, created.getId(), e.toString());
            }
        }
        return new ReservationResult(created, false);
    }

    private StockReservation createReservation(Actor actor, String productId, String sku, String merchantId, int qty, int hours) {
        Product product = productRepository.findById(productId).orElseThrow(() -> NotFoundException.product(productId));
        ProductVariant variant = product.findVariant(sku).orElseThrow(() -> NotFoundException.sku(sku));
        assertReservable(product, variant);

        // Étape 1 — verrouillage atomique du stock partagé (findAndModify conditionnel, aucun lire-puis-écrire).
        Optional<Product> locked = stockStore.reserve(productId, sku, qty);
        if (locked.isEmpty()) {
            Product current = productRepository.findById(productId).orElseThrow(() -> NotFoundException.product(productId));
            ProductVariant currentVariant = current.findVariant(sku).orElseThrow(() -> NotFoundException.sku(sku));
            assertReservable(current, currentVariant);
            throw new InsufficientStockException(sku, qty, currentVariant.getAvailableStock());
        }

        // Étape 2 — enregistrement de la réservation ; compensation si l'insertion échoue (pas de stock verrouillé orphelin).
        Instant now = Instant.now();
        StockReservation reservation = new StockReservation();
        reservation.setId("res_" + UUID.randomUUID().toString().replace("-", "").substring(0, 12));
        reservation.setProductId(productId);
        reservation.setVariantSku(sku);
        reservation.setSupplierId(product.getSupplierId());
        reservation.setMerchantId(merchantId);
        reservation.setReservedQty(qty);
        reservation.setRemainingQty(qty);
        reservation.setStatus(ReservationStatus.ACTIVE);
        reservation.setCreatedAt(now);
        reservation.setUpdatedAt(now);
        reservation.setExpiresAt(now.plus(Duration.ofHours(hours)));
        try {
            reservationStore.insert(reservation);
        } catch (RuntimeException insertFailure) {
            stockStore.release(productId, sku, qty);
            log.error("event=reservation_insert_failed productId={} sku={} qty={} reason={} action=stock_released",
                    productId, sku, qty, insertFailure.toString());
            throw insertFailure;
        }

        movements.record(productId, sku, MovementType.RESERVATION, qty, reservation.getId(), null, merchantId, actor);
        lowStockService.evaluate(locked.get(), sku);
        log.info("event=reservation_created reservationId={} productId={} sku={} merchantId={} qty={} expiresAt={}",
                reservation.getId(), productId, sku, merchantId, qty, reservation.getExpiresAt());
        return reservation;
    }

    private static void assertReservable(Product product, ProductVariant variant) {
        if (product.getStatus() != ProductStatus.ACTIVE) {
            throw new ConflictException("PRODUCT_NOT_ACTIVE", "Le produit " + product.getId() + " n'est pas actif (" + product.getStatus() + ")");
        }
        if (!variant.isActive()) {
            throw new ConflictException("VARIANT_NOT_ACTIVE", "La variante " + variant.getSku() + " est désactivée");
        }
    }

    /** merchantId : dérivé du jeton pour un MERCHANT (et contrôlé s'il est fourni), explicite pour ADMIN / SERVICE. */
    static String resolveMerchant(Actor actor, String requestedMerchantId) {
        boolean provided = requestedMerchantId != null && !requestedMerchantId.isBlank();
        if (actor.isPrivileged()) {
            if (!provided) {
                throw new BadRequestException("MERCHANT_ID_REQUIRED", "merchantId est obligatoire pour ADMIN / SERVICE");
            }
            return requestedMerchantId.trim();
        }
        if (provided && !requestedMerchantId.trim().equals(actor.merchantId())) {
            throw new ForbiddenOperationException("merchantId ne correspond pas à l'identité authentifiée");
        }
        return actor.merchantId();
    }

    // ---------------------------------------------------------------------------------------------- lire / annuler

    public StockReservation get(Actor actor, String productId, String reservationId) {
        StockReservation reservation = reservationStore.findById(reservationId)
                .filter(r -> r.getProductId().equals(productId))
                .orElseThrow(() -> NotFoundException.reservation(reservationId));
        assertCanAccess(actor, reservation);
        return reservation;
    }

    private static void assertCanAccess(Actor actor, StockReservation reservation) {
        if (actor.isPrivileged()) {
            return;
        }
        boolean owningMerchant = actor.isMerchant() && actor.merchantId().equals(reservation.getMerchantId());
        boolean owningSupplier = actor.isSupplier() && actor.supplierId().equals(reservation.getSupplierId());
        if (!owningMerchant && !owningSupplier) {
            throw new ForbiddenOperationException("Cette réservation n'appartient pas à l'identité authentifiée");
        }
    }

    /** Annule une réservation : la part non consommée retourne au stock partagé. Idempotent. */
    public StockReservation cancel(Actor actor, String productId, String reservationId) {
        StockReservation reservation = reservationStore.findById(reservationId)
                .filter(r -> r.getProductId().equals(productId))
                .orElseThrow(() -> NotFoundException.reservation(reservationId));
        if (!actor.isPrivileged() && !(actor.isMerchant() && actor.merchantId().equals(reservation.getMerchantId()))) {
            throw new ForbiddenOperationException("Seul le marchand propriétaire (ou ADMIN / SERVICE) peut annuler cette réservation");
        }
        return cancelReservation(reservationId, actor);
    }

    /** Annulation initiée par le système (événement ORDER_CANCELLED). Retourne vide si la réservation n'existe pas. */
    public Optional<StockReservation> cancelBySystem(String reservationId) {
        if (reservationStore.findById(reservationId).isEmpty()) {
            return Optional.empty();
        }
        return Optional.of(cancelReservation(reservationId, Actor.system()));
    }

    private StockReservation cancelReservation(String reservationId, Actor actor) {
        StockReservation current = reservationStore.findById(reservationId)
                .orElseThrow(() -> NotFoundException.reservation(reservationId));
        if (current.getStatus() == ReservationStatus.CONSUMED) {
            throw new ConflictException("RESERVATION_CONSUMED", "La réservation " + reservationId + " est entièrement consommée");
        }
        if (current.getStatus() == ReservationStatus.ACTIVE) {
            closeAndRelease(reservationId, ReservationStatus.CANCELLED, MovementType.RELEASE, actor, false);
        }
        return reservationStore.findById(reservationId).orElseThrow(() -> NotFoundException.reservation(reservationId));
    }

    // ---------------------------------------------------------------------------------------------- expiration

    /**
     * Libère les réservations ACTIVE dont expiresAt est dépassé, puis termine les libérations interrompues.
     * Sûr en concurrence (plusieurs instances, annulation ou consommation simultanées) : chaque réservation
     * ne peut être fermée qu'une seule fois (transition atomique ACTIVE -&gt; EXPIRED).
     */
    public int releaseExpired() {
        Instant now = Instant.now();
        int batch = properties.getReservation().getExpiryBatchSize();
        int released = 0;
        for (String id : reservationStore.findExpiredIds(now, batch)) {
            if (closeAndRelease(id, ReservationStatus.EXPIRED, MovementType.EXPIRATION, Actor.system(), true).isPresent()) {
                released++;
            }
        }
        healIncompleteReleases();
        return released;
    }

    /** Termine les libérations interrompues (statut terminal mais quantité restante jamais restituée). */
    public int healIncompleteReleases() {
        Instant threshold = Instant.now().minus(properties.getReservation().getReleaseHealAfter());
        int healed = 0;
        List<String> ids = reservationStore.findIncompleteReleaseIds(threshold, properties.getReservation().getExpiryBatchSize());
        for (String id : ids) {
            StockReservation r = reservationStore.findById(id).orElse(null);
            if (r == null) {
                continue;
            }
            MovementType type = r.getStatus() == ReservationStatus.EXPIRED ? MovementType.EXPIRATION : MovementType.RELEASE;
            if (releaseRemainingStock(id, type, Actor.system()) > 0) {
                healed++;
                log.warn("event=reservation_release_healed reservationId={}", id);
            }
        }
        return healed;
    }

    // ---------------------------------------------------------------------------------------------- libération

    /** Ferme (transition atomique) puis restitue la quantité restante. Vide si une autre transition avait déjà gagné. */
    Optional<StockReservation> closeAndRelease(String reservationId, ReservationStatus target, MovementType movementType,
                                               Actor actor, boolean onlyIfExpired) {
        Optional<StockReservation> before = reservationStore.close(reservationId, target, Instant.now(), onlyIfExpired);
        if (before.isEmpty()) {
            return Optional.empty();
        }
        if (before.get().getRemainingQty() == 0) {
            // tout le quota était déjà consommé : rien à restituer, le statut reflète la consommation
            reservationStore.relabelConsumed(reservationId, Instant.now());
        }
        releaseRemainingStock(reservationId, movementType, actor);
        log.info("event=reservation_closed reservationId={} status={} remainingReleased={}", reservationId, target,
                before.get().getRemainingQty());
        return before;
    }

    /** Réclame la quantité restante (compare-and-set) et la restitue au stock partagé. Retourne la quantité restituée. */
    int releaseRemainingStock(String reservationId, MovementType movementType, Actor actor) {
        int qty = reservationStore.claimRemaining(reservationId);
        if (qty <= 0) {
            return 0;
        }
        StockReservation reservation = reservationStore.findById(reservationId).orElseThrow();
        Optional<Product> updated = stockStore.release(reservation.getProductId(), reservation.getVariantSku(), qty);
        if (updated.isEmpty()) {
            log.error("event=stock_release_failed reservationId={} productId={} sku={} qty={} reason=counters_inconsistent",
                    reservationId, reservation.getProductId(), reservation.getVariantSku(), qty);
            return 0;
        }
        movements.record(reservation.getProductId(), reservation.getVariantSku(), movementType, qty, reservationId,
                null, reservation.getMerchantId(), actor);
        lowStockService.evaluate(updated.get(), reservation.getVariantSku());
        return qty;
    }
}
