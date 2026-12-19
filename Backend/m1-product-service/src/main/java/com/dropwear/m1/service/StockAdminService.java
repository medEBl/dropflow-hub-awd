package com.dropwear.m1.service;

import java.util.Optional;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;

import com.dropwear.m1.config.M1Properties;
import com.dropwear.m1.domain.MovementType;
import com.dropwear.m1.domain.ProcessedOperation;
import com.dropwear.m1.domain.Product;
import com.dropwear.m1.domain.ProductVariant;
import com.dropwear.m1.domain.StockMovement;
import com.dropwear.m1.exception.BadRequestException;
import com.dropwear.m1.exception.ConflictException;
import com.dropwear.m1.exception.NotFoundException;
import com.dropwear.m1.repository.IdempotencyStore;
import com.dropwear.m1.repository.ProductRepository;
import com.dropwear.m1.repository.ProductStockStore;
import com.dropwear.m1.repository.StockMovementRepository;
import com.dropwear.m1.security.Actor;
import com.dropwear.m1.web.dto.StockDtos.RestockRequest;
import com.dropwear.m1.web.dto.StockDtos.SetStockRequest;
import com.dropwear.m1.web.dto.StockDtos.StockResponse;

/** Réapprovisionnement, correction du stock physique et consultation du journal des mouvements. */
@Service
public class StockAdminService {

    private static final Logger log = LoggerFactory.getLogger(StockAdminService.class);
    private static final int MAX_CAS_ATTEMPTS = 5;

    private final ProductRepository productRepository;
    private final ProductStockStore stockStore;
    private final IdempotencyStore idempotencyStore;
    private final StockMovementRepository movementRepository;
    private final MovementRecorder movements;
    private final LowStockService lowStockService;
    private final M1Properties properties;

    public StockAdminService(ProductRepository productRepository, ProductStockStore stockStore,
                             IdempotencyStore idempotencyStore, StockMovementRepository movementRepository,
                             MovementRecorder movements, LowStockService lowStockService, M1Properties properties) {
        this.productRepository = productRepository;
        this.stockStore = stockStore;
        this.idempotencyStore = idempotencyStore;
        this.movementRepository = movementRepository;
        this.movements = movements;
        this.lowStockService = lowStockService;
        this.properties = properties;
    }

    /** Entrée de stock : physical +q, available +q. Idempotent si {@code referenceId} est fourni (ex. retour M6). */
    public StockResponse restock(Actor actor, String productId, RestockRequest request) {
        Product product = productRepository.findById(productId).orElseThrow(() -> NotFoundException.product(productId));
        ProductService.assertCanManage(actor, product);
        String sku = ProductService.normalizeSku(request.variantSku());
        product.findVariant(sku).orElseThrow(() -> NotFoundException.sku(sku));
        int qty = request.quantity();

        String operationKey = null;
        if (request.referenceId() != null && !request.referenceId().isBlank()) {
            operationKey = "restock:" + productId + ":" + sku + ":" + request.referenceId().trim();
            IdempotencyStore.Claim claim = idempotencyStore.claim(operationKey, ProcessedOperation.Kind.REQUEST,
                    properties.getIdempotency().getLease());
            if (claim instanceof IdempotencyStore.Completed) {
                log.info("event=restock_replayed key={}", operationKey);
                return snapshot(productRepository.findById(productId).orElseThrow(), sku, true);
            }
            if (claim instanceof IdempotencyStore.InProgress) {
                throw new ConflictException("REQUEST_IN_PROGRESS", "Un réapprovisionnement avec cette référence est déjà en cours");
            }
        }
        try {
            Product updated = stockStore.addStock(productId, sku, qty).orElseThrow(() -> NotFoundException.sku(sku));
            movements.record(productId, sku, MovementType.RESTOCK, qty, null, request.referenceId(), null, actor);
            lowStockService.evaluate(updated, sku);
            if (operationKey != null) {
                idempotencyStore.complete(operationKey, "done");
            }
            log.info("event=stock_restocked productId={} sku={} qty={}", productId, sku, qty);
            return snapshot(updated, sku, false);
        } catch (RuntimeException failure) {
            if (operationKey != null) {
                idempotencyStore.abandon(operationKey);
            }
            throw failure;
        }
    }

    /** Fixe le stock physique (inventaire) par compare-and-set ; refusé si inférieur au stock réservé. */
    public StockResponse setPhysicalStock(Actor actor, String productId, SetStockRequest request) {
        String sku = ProductService.normalizeSku(request.variantSku());
        int target = request.physicalStock();
        for (int attempt = 1; attempt <= MAX_CAS_ATTEMPTS; attempt++) {
            Product product = productRepository.findById(productId).orElseThrow(() -> NotFoundException.product(productId));
            ProductService.assertCanManage(actor, product);
            ProductVariant variant = product.findVariant(sku).orElseThrow(() -> NotFoundException.sku(sku));
            int current = variant.getPhysicalStock();
            if (target == current) {
                return snapshot(product, sku, false);
            }
            if (target < variant.getReservedStock()) {
                throw new ConflictException("STOCK_BELOW_RESERVED", "Le stock physique (" + target
                        + ") ne peut pas être inférieur au stock réservé (" + variant.getReservedStock() + ")");
            }
            Optional<Product> updated = stockStore.compareAndSetPhysical(productId, sku, current, target);
            if (updated.isPresent()) {
                movements.record(productId, sku, MovementType.ADJUSTMENT, Math.abs(target - current), null,
                        "set:" + current + "->" + target, null, actor);
                lowStockService.evaluate(updated.get(), sku);
                log.info("event=stock_adjusted productId={} sku={} from={} to={}", productId, sku, current, target);
                return snapshot(updated.get(), sku, false);
            }
        }
        throw new ConflictException("CONCURRENT_STOCK_UPDATE", "Mise à jour concurrente du stock, réessayez");
    }

    public Page<StockMovement> movements(Actor actor, String productId, String sku, int page, int size) {
        if (page < 0 || size < 1 || size > 100) {
            throw new BadRequestException("INVALID_PAGINATION", "page >= 0 et 1 <= size <= 100");
        }
        Product product = productRepository.findById(productId).orElseThrow(() -> NotFoundException.product(productId));
        ProductService.assertCanManage(actor, product);
        PageRequest pageable = PageRequest.of(page, size, Sort.by(Sort.Direction.DESC, "createdAt").and(Sort.by("id")));
        return sku == null || sku.isBlank()
                ? movementRepository.findByProductId(productId, pageable)
                : movementRepository.findByProductIdAndVariantSku(productId, ProductService.normalizeSku(sku), pageable);
    }

    private static StockResponse snapshot(Product product, String sku, boolean duplicate) {
        ProductVariant v = product.findVariant(sku).orElseThrow(() -> NotFoundException.sku(sku));
        return new StockResponse(product.getId(), sku, v.getPhysicalStock(), v.getReservedStock(), v.getAvailableStock(),
                v.getLowStockThreshold(), duplicate);
    }
}
