package com.dropwear.m1.service;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.stereotype.Service;

import com.dropwear.m1.config.M1Properties;
import com.dropwear.m1.domain.MovementType;
import com.dropwear.m1.domain.Product;
import com.dropwear.m1.domain.StockDeduction;
import com.dropwear.m1.domain.ProductStatus;
import com.dropwear.m1.domain.ProductVariant;
import com.dropwear.m1.exception.BadRequestException;
import com.dropwear.m1.exception.ConflictException;
import com.dropwear.m1.exception.ForbiddenOperationException;
import com.dropwear.m1.exception.NotFoundException;
import com.dropwear.m1.repository.ProductRepository;
import com.dropwear.m1.security.Actor;
import com.dropwear.m1.web.dto.ProductDtos.CreateProductRequest;
import com.dropwear.m1.web.dto.ProductDtos.PageResponse;
import com.dropwear.m1.web.dto.ProductDtos.UpdateProductRequest;
import com.dropwear.m1.web.dto.ProductDtos.UpdateVariantRequest;
import com.dropwear.m1.web.dto.ProductDtos.VariantRequest;

/** Catalogue B2B : publication, consultation, mise à jour des produits et variantes (SKU). */
@Service
public class ProductService {

    private static final Logger log = LoggerFactory.getLogger(ProductService.class);

    private final ProductRepository productRepository;
    private final MongoTemplate mongo;
    private final MovementRecorder movements;
    private final LowStockService lowStockService;
    private final M1Properties properties;

    public ProductService(ProductRepository productRepository, MongoTemplate mongo, MovementRecorder movements,
                          LowStockService lowStockService, M1Properties properties) {
        this.productRepository = productRepository;
        this.mongo = mongo;
        this.movements = movements;
        this.lowStockService = lowStockService;
        this.properties = properties;
    }

    public static String normalizeSku(String sku) {
        return sku == null ? null : sku.trim().toUpperCase(Locale.ROOT);
    }

    /** Une chaîne vide ou blanche (champ vidé dans un formulaire) équivaut à « pas d'image ». */
    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }

    // ---------------------------------------------------------------------------------------------- création

    public Product create(Actor actor, CreateProductRequest request) {
        String supplierId = resolveSupplierForCreation(actor, request.supplierId());

        Set<String> seen = new HashSet<>();
        List<ProductVariant> variants = new ArrayList<>();
        for (VariantRequest vr : request.variants()) {
            String sku = normalizeSku(vr.sku());
            if (!seen.add(sku)) {
                throw new BadRequestException("DUPLICATE_SKU_IN_REQUEST", "SKU en double dans la requête : " + sku);
            }
            variants.add(newVariant(sku, vr));
        }
        List<Product> clashing = productRepository.findByVariantsSkuIn(seen);
        if (!clashing.isEmpty()) {
            throw new ConflictException("SKU_ALREADY_EXISTS", "SKU déjà utilisé par un autre produit : "
                    + clashing.stream().flatMap(p -> p.getVariants().stream()).map(ProductVariant::getSku)
                    .filter(seen::contains).distinct().toList());
        }

        Instant now = Instant.now();
        Product product = new Product();
        product.setId("prd_" + UUID.randomUUID().toString().replace("-", "").substring(0, 12));
        product.setSupplierId(supplierId);
        product.setName(request.name().trim());
        product.setDescription(request.description());
        product.setBrand(request.brand());
        product.setImageUrl(blankToNull(request.imageUrl()));
        product.setCategory(request.category());
        product.setCurrency(request.currency() != null ? request.currency().toUpperCase(Locale.ROOT)
                : properties.getDefaultCurrency());
        product.setStatus(Boolean.FALSE.equals(request.publish()) ? ProductStatus.DRAFT : ProductStatus.ACTIVE);
        product.setAttributes(request.attributes() == null ? new LinkedHashMap<>() : new LinkedHashMap<>(request.attributes()));
        product.setVariants(variants);
        product.setCreatedAt(now);
        product.setUpdatedAt(now);

        try {
            productRepository.insert(product);
        } catch (DuplicateKeyException duplicate) {
            // course entre la vérification et l'insertion : l'index unique sur variants.sku fait foi
            throw new ConflictException("SKU_ALREADY_EXISTS", "Un SKU de ce produit existe déjà");
        }
        for (ProductVariant v : variants) {
            if (v.getPhysicalStock() > 0) {
                movements.record(product.getId(), v.getSku(), MovementType.INITIAL_STOCK, v.getPhysicalStock(), null,
                        "product-created", null, actor);
            }
            lowStockService.evaluate(product, v.getSku());
        }
        log.info("event=product_created productId={} supplierId={} status={} variants={}", product.getId(), supplierId,
                product.getStatus(), variants.size());
        return product;
    }

    private ProductVariant newVariant(String sku, VariantRequest vr) {
        ProductVariant v = new ProductVariant();
        v.setSku(sku);
        v.setAttributes(vr.attributes() == null ? new LinkedHashMap<>() : new LinkedHashMap<>(vr.attributes()));
        v.setWholesalePrice(vr.wholesalePrice());
        int stock = vr.initialStock() == null ? 0 : vr.initialStock();
        v.setPhysicalStock(stock);
        v.setReservedStock(0);
        v.setAvailableStock(stock);
        v.setLowStockThreshold(vr.lowStockThreshold() == null ? properties.getStock().getDefaultLowStockThreshold()
                : vr.lowStockThreshold());
        v.setLowStockAlerted(false);
        v.setActive(true);
        return v;
    }

    private String resolveSupplierForCreation(Actor actor, String requestedSupplierId) {
        if (actor.isPrivileged()) {
            if (requestedSupplierId == null || requestedSupplierId.isBlank()) {
                throw new BadRequestException("SUPPLIER_ID_REQUIRED", "supplierId est obligatoire pour un ADMIN");
            }
            return requestedSupplierId.trim();
        }
        // Un fournisseur ne publie que pour lui-même : l'identifiant vient du jeton, jamais du client.
        if (requestedSupplierId != null && !requestedSupplierId.isBlank() && !requestedSupplierId.equals(actor.supplierId())) {
            throw new ForbiddenOperationException("supplierId ne correspond pas à l'identité authentifiée");
        }
        return actor.supplierId();
    }

    // ---------------------------------------------------------------------------------------------- lecture

    public Product get(Actor actor, String productId) {
        Product product = productRepository.findById(productId).orElseThrow(() -> NotFoundException.product(productId));
        if (!isVisible(actor, product)) {
            throw NotFoundException.product(productId);
        }
        return product;
    }

    /** Produit + variante pour une vérification de SKU (M2). */
    public Product getBySku(Actor actor, String rawSku) {
        String sku = normalizeSku(rawSku);
        Product product = productRepository.findByVariantsSku(sku).orElseThrow(() -> NotFoundException.sku(sku));
        if (!isVisible(actor, product)) {
            throw NotFoundException.sku(sku);
        }
        return product;
    }

    /** Un produit non ACTIVE n'est visible que de son fournisseur, des ADMIN et des services internes. */
    private boolean isVisible(Actor actor, Product product) {
        return product.getStatus() == ProductStatus.ACTIVE || ProductMapper.seesInternalStock(actor, product);
    }

    public record Filters(String q, String supplierId, String category, ProductStatus status,
                          BigDecimal minPrice, BigDecimal maxPrice, Boolean inStock) {
    }

    public PageResponse<Product> list(Actor actor, Filters filters, int page, int size) {
        if (page < 0 || size < 1 || size > 100) {
            throw new BadRequestException("INVALID_PAGINATION", "page >= 0 et 1 <= size <= 100");
        }
        if (filters.minPrice() != null && filters.maxPrice() != null && filters.minPrice().compareTo(filters.maxPrice()) > 0) {
            throw new BadRequestException("INVALID_PRICE_RANGE", "minPrice doit être <= maxPrice");
        }
        List<Criteria> and = new ArrayList<>();

        // Catalogue actif par défaut ; les autres statuts ne sont visibles que de leur propriétaire / admin / service.
        boolean ownProducts = actor.isSupplier() && filters.supplierId() != null && filters.supplierId().equals(actor.supplierId());
        if (actor.isPrivileged() || ownProducts) {
            and.add(Criteria.where("status").is(filters.status() != null ? filters.status() : ProductStatus.ACTIVE));
        } else {
            if (filters.status() != null && filters.status() != ProductStatus.ACTIVE) {
                throw new ForbiddenOperationException("Seuls les produits ACTIVE sont consultables");
            }
            and.add(Criteria.where("status").is(ProductStatus.ACTIVE));
        }
        if (filters.supplierId() != null && !filters.supplierId().isBlank()) {
            and.add(Criteria.where("supplierId").is(filters.supplierId().trim()));
        }
        if (filters.category() != null && !filters.category().isBlank()) {
            and.add(Criteria.where("category").regex("^" + Pattern.quote(filters.category().trim()) + "$", "i"));
        }
        if (filters.q() != null && !filters.q().isBlank()) {
            String regex = Pattern.quote(filters.q().trim());
            and.add(new Criteria().orOperator(
                    Criteria.where("name").regex(regex, "i"),
                    Criteria.where("brand").regex(regex, "i"),
                    Criteria.where("variants.sku").regex(regex, "i")));
        }
        // Les filtres de prix et de stock portent sur UNE MÊME variante : $elemMatch sur variants[].
        List<Criteria> variantConditions = new ArrayList<>();
        if (filters.minPrice() != null || filters.maxPrice() != null) {
            Criteria price = Criteria.where("wholesalePrice");
            if (filters.minPrice() != null) {
                price = price.gte(filters.minPrice());
            }
            if (filters.maxPrice() != null) {
                price = price.lte(filters.maxPrice());
            }
            variantConditions.add(price);
        }
        if (Boolean.TRUE.equals(filters.inStock())) {
            variantConditions.add(Criteria.where("availableStock").gt(0));
        }
        if (!variantConditions.isEmpty()) {
            and.add(Criteria.where("variants").elemMatch(new Criteria().andOperator(variantConditions)));
        }

        Query query = new Query(new Criteria().andOperator(and));
        long total = mongo.count(query, Product.class);
        Pageable pageable = PageRequest.of(page, size, Sort.by(Sort.Direction.DESC, "createdAt").and(Sort.by("id")));
        List<Product> content = mongo.find(Query.of(query).with(pageable), Product.class);
        int totalPages = (int) Math.ceil(total / (double) size);
        return new PageResponse<>(content, page, size, total, totalPages);
    }

    // ---------------------------------------------------------------------------------------------- gestion

    public Product update(Actor actor, String productId, UpdateProductRequest request) {
        Product product = loadManaged(actor, productId);
        if (request.name() != null) {
            product.setName(request.name().trim());
        }
        if (request.description() != null) {
            product.setDescription(request.description());
        }
        if (request.brand() != null) {
            product.setBrand(request.brand());
        }
        if (request.imageUrl() != null) {
            product.setImageUrl(blankToNull(request.imageUrl()));   // chaîne vide : retire l'image
        }
        if (request.category() != null) {
            product.setCategory(request.category());
        }
        if (request.attributes() != null) {
            product.setAttributes(new LinkedHashMap<>(request.attributes()));
        }
        // Mise à jour ciblée des champs descriptifs : ne touche jamais aux compteurs de stock (écrits atomiquement ailleurs).
        org.springframework.data.mongodb.core.query.Update update = new org.springframework.data.mongodb.core.query.Update()
                .set("name", product.getName()).set("description", product.getDescription())
                .set("brand", product.getBrand()).set("imageUrl", product.getImageUrl()).set("category", product.getCategory())
                .set("attributes", product.getAttributes()).set("updatedAt", Instant.now());
        mongo.updateFirst(new Query(Criteria.where("_id").is(productId)), update, Product.class);
        return productRepository.findById(productId).orElseThrow(() -> NotFoundException.product(productId));
    }

    public Product changeStatus(Actor actor, String productId, ProductStatus status) {
        Product product = loadManaged(actor, productId);
        org.springframework.data.mongodb.core.query.Update update = new org.springframework.data.mongodb.core.query.Update()
                .set("status", status).set("updatedAt", Instant.now());
        mongo.updateFirst(new Query(Criteria.where("_id").is(productId)), update, Product.class);
        Product updated = productRepository.findById(productId).orElseThrow(() -> NotFoundException.product(productId));
        if (status == ProductStatus.ACTIVE && product.getStatus() != ProductStatus.ACTIVE) {
            updated.getVariants().forEach(v -> lowStockService.evaluate(updated, v.getSku()));
        }
        log.info("event=product_status_changed productId={} from={} to={}", productId, product.getStatus(), status);
        return updated;
    }

    public Product addVariant(Actor actor, String productId, VariantRequest request) {
        loadManaged(actor, productId);
        String sku = normalizeSku(request.sku());
        if (!productRepository.findByVariantsSkuIn(List.of(sku)).isEmpty()) {
            throw new ConflictException("SKU_ALREADY_EXISTS", "SKU déjà utilisé : " + sku);
        }
        ProductVariant variant = newVariant(sku, request);
        try {
            mongo.updateFirst(new Query(Criteria.where("_id").is(productId)),
                    new org.springframework.data.mongodb.core.query.Update().push("variants", variant).set("updatedAt", Instant.now()),
                    Product.class);
        } catch (DuplicateKeyException duplicate) {
            throw new ConflictException("SKU_ALREADY_EXISTS", "SKU déjà utilisé : " + sku);
        }
        Product updated = productRepository.findById(productId).orElseThrow(() -> NotFoundException.product(productId));
        if (variant.getPhysicalStock() > 0) {
            movements.record(productId, sku, MovementType.INITIAL_STOCK, variant.getPhysicalStock(), null, "variant-added", null, actor);
        }
        lowStockService.evaluate(updated, sku);
        return updated;
    }

    public Product updateVariant(Actor actor, String productId, String rawSku, UpdateVariantRequest request) {
        loadManaged(actor, productId);
        String sku = normalizeSku(rawSku);
        org.springframework.data.mongodb.core.query.Update update = new org.springframework.data.mongodb.core.query.Update()
                .set("updatedAt", Instant.now());
        if (request.wholesalePrice() != null) {
            update.set("variants.$.wholesalePrice", request.wholesalePrice());
        }
        if (request.attributes() != null) {
            update.set("variants.$.attributes", new LinkedHashMap<>(request.attributes()));
        }
        if (request.lowStockThreshold() != null) {
            update.set("variants.$.lowStockThreshold", request.lowStockThreshold());
        }
        if (request.active() != null) {
            update.set("variants.$.active", request.active());
        }
        var result = mongo.updateFirst(new Query(Criteria.where("_id").is(productId).and("variants.sku").is(sku)),
                update, Product.class);
        if (result.getMatchedCount() == 0) {
            throw NotFoundException.sku(sku);
        }
        Product updated = productRepository.findById(productId).orElseThrow(() -> NotFoundException.product(productId));
        if (request.lowStockThreshold() != null) {
            lowStockService.evaluate(updated, sku);
        }
        return updated;
    }

    /**
     * Suppression définitive, réservée aux produits que rien n'utilise : pas en vente, aucun stock réservé et aucune
     * commande (M3 doit pouvoir rendre le stock, M5 relit le produit). Sinon on l'archive. Le journal est conservé.
     */
    public void delete(Actor actor, String productId) {
        Product product = loadManaged(actor, productId);
        if (product.getStatus() == ProductStatus.ACTIVE) {
            throw new ConflictException("PRODUCT_STILL_ACTIVE", "Retirez le produit de la vente avant de le supprimer");
        }
        if (mongo.exists(new Query(Criteria.where("productId").is(productId)), StockDeduction.class)) {
            throw new ConflictException("PRODUCT_HAS_ORDERS", "Ce produit figure dans des commandes : archivez-le");
        }
        // Condition reprise dans la suppression elle-même : une remise en vente ou une réservation concurrente l'annule.
        Query removable = new Query(Criteria.where("_id").is(productId)
                .and("status").ne(ProductStatus.ACTIVE)
                .and("variants").not().elemMatch(Criteria.where("reservedStock").gt(0)));
        if (mongo.remove(removable, Product.class).getDeletedCount() == 0) {
            throw new ConflictException("PRODUCT_HAS_RESERVATIONS", "Des unités sont réservées sur ce produit");
        }
        log.info("event=product_deleted productId={} supplierId={}", productId, product.getSupplierId());
    }

    /** Charge un produit que l'appelant a le droit de gérer (propriétaire, ADMIN ou service). */
    Product loadManaged(Actor actor, String productId) {
        Product product = productRepository.findById(productId).orElseThrow(() -> NotFoundException.product(productId));
        assertCanManage(actor, product);
        return product;
    }

    static void assertCanManage(Actor actor, Product product) {
        if (actor.isPrivileged()) {
            return;
        }
        if (actor.isSupplier() && actor.supplierId().equals(product.getSupplierId())) {
            return;
        }
        throw new ForbiddenOperationException("Ce produit n'appartient pas au fournisseur authentifié");
    }
}
