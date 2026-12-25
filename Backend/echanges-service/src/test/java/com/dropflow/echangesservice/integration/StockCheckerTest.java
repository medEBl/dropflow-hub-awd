package com.dropflow.echangesservice.integration;

import com.dropflow.echangesservice.client.dto.ProductView;
import com.dropflow.echangesservice.client.dto.ProductView.Variant;
import com.dropflow.echangesservice.client.dto.SkuView;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** How M1's answers become one stock figure. */
class StockCheckerTest {

    @Test
    void aProductCountsItsBestSuppliedActiveVariantNotTheSum() {
        ProductView product = new ProductView("prd_1", "ACTIVE", List.of(
                new Variant("TEE-M", 3, true), new Variant("TEE-L", 5, true), new Variant("TEE-XL", 90, false)));

        assertThat(StockChecker.stockOf(product)).isEqualTo(5);
    }

    @Test
    void aProductNotOnSaleHasNoStock() {
        assertThat(StockChecker.stockOf(new ProductView("prd_1", "ARCHIVED", List.of(new Variant("TEE-M", 3, true))))).isZero();
        assertThat(StockChecker.stockOf(new ProductView("prd_1", "ACTIVE", null))).isZero();
    }

    @Test
    void aSkuCountsOnlyWhenProductAndVariantAreActive() {
        assertThat(StockChecker.stockOf(new SkuView("prd_1", "TEE-M", "ACTIVE", true, 7))).isEqualTo(7);
        assertThat(StockChecker.stockOf(new SkuView("prd_1", "TEE-M", "ACTIVE", false, 7))).isZero();
        assertThat(StockChecker.stockOf(new SkuView("prd_1", "TEE-M", "DRAFT", true, 7))).isZero();
    }
}
