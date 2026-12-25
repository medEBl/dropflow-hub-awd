package com.dropwear.m1.service;

import java.util.LinkedHashMap;

import com.dropwear.m1.domain.Product;
import com.dropwear.m1.domain.ProductVariant;
import com.dropwear.m1.domain.StockMovement;
import com.dropwear.m1.domain.StockReservation;
import com.dropwear.m1.security.Actor;
import com.dropwear.m1.web.dto.ProductDtos.ProductResponse;
import com.dropwear.m1.web.dto.ProductDtos.SkuLookupResponse;
import com.dropwear.m1.web.dto.ProductDtos.VariantResponse;
import com.dropwear.m1.web.dto.StockDtos.MovementResponse;
import com.dropwear.m1.web.dto.StockDtos.ReservationResponse;

/** Conversion entités -&gt; DTO ; masque les compteurs internes aux marchands. */
public final class ProductMapper {

    private ProductMapper() {
    }

    public static boolean seesInternalStock(Actor actor, Product product) {
        return actor.isPrivileged() || (actor.isSupplier() && actor.supplierId().equals(product.getSupplierId()));
    }

    public static ProductResponse toResponse(Product product, Actor actor) {
        boolean internal = seesInternalStock(actor, product);
        return new ProductResponse(
                product.getId(), product.getSupplierId(), product.getName(), product.getDescription(), product.getBrand(), product.getImageUrl(),
                product.getCategory(), product.getCurrency(), product.getStatus(),
                product.getAttributes() == null ? null : new LinkedHashMap<>(product.getAttributes()),
                product.getVariants().stream().map(v -> toResponse(v, internal)).toList(),
                product.getCreatedAt(), product.getUpdatedAt());
    }

    public static VariantResponse toResponse(ProductVariant v, boolean internal) {
        return new VariantResponse(v.getSku(),
                v.getAttributes() == null ? null : new LinkedHashMap<>(v.getAttributes()),
                v.getWholesalePrice(),
                internal ? v.getPhysicalStock() : null,
                internal ? v.getReservedStock() : null,
                v.getAvailableStock(), v.getLowStockThreshold(), v.isActive());
    }

    public static SkuLookupResponse toSkuLookup(Product product, ProductVariant v) {
        return new SkuLookupResponse(product.getId(), v.getSku(), product.getName(), product.getSupplierId(),
                product.getStatus(), v.isActive(), v.getWholesalePrice(), product.getCurrency(), v.getAvailableStock());
    }

    public static ReservationResponse toResponse(StockReservation r) {
        return new ReservationResponse(r.getId(), r.getStatus().name(), r.getProductId(), r.getVariantSku(),
                r.getMerchantId(), r.getReservedQty(), r.getConsumedQty(), r.getReleasedQty(), r.getRemainingQty(),
                r.getCreatedAt(), r.getExpiresAt());
    }

    public static MovementResponse toResponse(StockMovement m) {
        return new MovementResponse(m.getId(), m.getProductId(), m.getVariantSku(), m.getType(), m.getQuantity(),
                m.getReservationId(), m.getReferenceId(), m.getMerchantId(), m.getActor(), m.getCreatedAt());
    }
}
