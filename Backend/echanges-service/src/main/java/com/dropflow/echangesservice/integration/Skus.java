package com.dropflow.echangesservice.integration;

import java.util.Locale;

/** M1 stores its SKUs in upper case: M6 writes them the same way, so "tee-blk-l" and "TEE-BLK-L" are one size. */
public final class Skus {

    private Skus() {
    }

    /** @return the SKU as M1 writes it, or null if there is none */
    public static String normalize(String sku) {
        return sku == null || sku.isBlank() ? null : sku.trim().toUpperCase(Locale.ROOT);
    }
}
