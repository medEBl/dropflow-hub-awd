package com.dropflow.echangesservice.integration;

import com.dropflow.echangesservice.client.dto.ProductAvailability;
import com.dropflow.echangesservice.client.dto.ProductView;
import com.dropflow.echangesservice.client.dto.ProductView.Variant;
import com.dropflow.echangesservice.client.dto.SkuView;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** How M1's answers become one stock figure. */
class StockCheckerTest {

    private static ProductAvailability product(String status, int quantity, Variant... variants) {
        return StockChecker.of("prd_1", new ProductView("prd_1", status, List.of(variants)), quantity);
    }

    private static ProductAvailability sku(String status, boolean active) {
        return StockChecker.of("tee-m", new SkuView("prd_1", "TEE-M", status, active, 7), 1);
    }

    @Test
    void aProductCountsItsBestSuppliedActiveVariantButCannotSayWhichToShip() {
        ProductAvailability tee = product("ACTIVE", 5,
                new Variant("TEE-M", 3, true), new Variant("TEE-L", 5, true), new Variant("TEE-XL", 90, false));

        assertThat(tee).isEqualTo(new ProductAvailability("prd_1", "prd_1", null, true, 5));
        assertThat(product("ACTIVE", 6, new Variant("TEE-M", 3, true), new Variant("TEE-L", 5, true)).available()).isFalse();
    }

    @Test
    void aProductWithOneVariantOnSaleShipsThatOne() {
        assertThat(product("ACTIVE", 1, new Variant("MUG", 3, true), new Variant("MUG-OLD", 9, false)).sku()).isEqualTo("MUG");
    }

    @Test
    void aProductNotOnSaleHasNoStock() {
        assertThat(product("ARCHIVED", 1, new Variant("TEE-M", 3, true)).stock()).isZero();
        assertThat(StockChecker.of("prd_1", new ProductView("prd_1", "ACTIVE", null), 1).available()).isFalse();
    }

    @Test
    void aSkuCountsOnlyWhenProductAndVariantAreActive() {
        assertThat(sku("ACTIVE", true)).isEqualTo(new ProductAvailability("tee-m", "prd_1", "TEE-M", true, 7));
        assertThat(sku("ACTIVE", false).stock()).isZero();
        assertThat(sku("DRAFT", true).stock()).isZero();
    }
}
