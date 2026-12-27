package com.dropwear.m1.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.util.List;
import java.util.Set;

import org.junit.jupiter.api.Test;

import com.dropwear.m1.domain.Product;
import com.dropwear.m1.domain.ProductStatus;
import com.dropwear.m1.domain.ProductVariant;
import com.dropwear.m1.security.Actor;
import com.dropwear.m1.web.dto.ProductDtos.ProductResponse;

/** Les compteurs internes (physique / réservé) ne sont visibles que du fournisseur propriétaire, d'un ADMIN et des services. */
class ProductMapperTest {

    private static Product product() {
        ProductVariant v = new ProductVariant();
        v.setSku("WATCH-BLK-PRO");
        v.setWholesalePrice(new BigDecimal("129.900"));
        v.setPhysicalStock(100);
        v.setReservedStock(30);
        v.setAvailableStock(70);
        v.setLowStockThreshold(10);
        v.setActive(true);
        Product p = new Product();
        p.setId("prd_901");
        p.setSupplierId("sup_1");
        p.setName("Montre");
        p.setStatus(ProductStatus.ACTIVE);
        p.setVariants(List.of(v));
        return p;
    }

    private static Actor actor(String id, String... roles) {
        return new Actor(id, id, id, Set.of(roles));
    }

    @Test
    void merchantSeesOnlyTheSharedAvailableStock() {
        ProductResponse response = ProductMapper.toResponse(product(), actor("merch_42", "MERCHANT"));
        assertThat(response.variants().get(0).physicalStock()).isNull();
        assertThat(response.variants().get(0).reservedStock()).isNull();
        assertThat(response.variants().get(0).availableStock()).isEqualTo(70);
        assertThat(response.variants().get(0).wholesalePrice()).isEqualByComparingTo("129.900");
    }

    @Test
    void owningSupplierSeesInternalCounters() {
        ProductResponse response = ProductMapper.toResponse(product(), actor("sup_1", "SUPPLIER"));
        assertThat(response.variants().get(0).physicalStock()).isEqualTo(100);
        assertThat(response.variants().get(0).reservedStock()).isEqualTo(30);
    }

    @Test
    void anotherSupplierDoesNotSeeInternalCounters() {
        ProductResponse response = ProductMapper.toResponse(product(), actor("sup_2", "SUPPLIER"));
        assertThat(response.variants().get(0).physicalStock()).isNull();
    }

    @Test
    void adminAndInternalServicesSeeInternalCounters() {
        assertThat(ProductMapper.toResponse(product(), actor("a", "ADMIN")).variants().get(0).physicalStock()).isEqualTo(100);
        assertThat(ProductMapper.toResponse(product(), actor("s", "SERVICE")).variants().get(0).reservedStock()).isEqualTo(30);
    }
}
