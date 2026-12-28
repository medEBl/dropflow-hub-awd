package com.dropwear.m1.config;

import java.time.Duration;

import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/** Paramètres métier de M1 (préfixe {@code dropflow.m1}), surchargeables depuis le Config Server. */
@Component
@ConfigurationProperties(prefix = "dropflow.m1")
@Getter
@Setter
public class M1Properties {

    private String defaultCurrency = "TND";

    private final Reservation reservation = new Reservation();
    private final Stock stock = new Stock();
    private final Idempotency idempotency = new Idempotency();
    private final Security security = new Security();

    @Getter
    @Setter
    public static class Reservation {
        /** Durée appliquée si la requête ne précise pas durationHours. */
        private int defaultDurationHours = 48;
        private int maxDurationHours = 720;
        private int maxQuantity = 100_000;
        /** Active la tâche planifiée de libération des réservations expirées. */
        private boolean expiryEnabled = true;
        private Duration expiryScanInterval = Duration.ofSeconds(30);
        private int expiryBatchSize = 200;
        /** Les libérations interrompues (crash) plus anciennes que ce délai sont terminées par la tâche planifiée. */
        private Duration releaseHealAfter = Duration.ofMinutes(2);
    }

    @Getter
    @Setter
    public static class Stock {
        /** Seuil « stock faible » par défaut d'un SKU (stock partagé disponible). */
        private int defaultLowStockThreshold = 10;
    }

    @Getter
    @Setter
    public static class Idempotency {
        /** Bail d'un traitement en cours ; au-delà il peut être repris (crash du premier traitement). */
        private Duration lease = Duration.ofMinutes(2);
    }

    @Getter
    @Setter
    public static class Security {
        /** Claim JWT portant l'identifiant fournisseur ; à défaut, le « sub » du jeton. */
        private String supplierIdClaim = "supplier_id";
        /** Claim JWT portant l'identifiant marchand ; à défaut, le « sub » du jeton. */
        private String merchantIdClaim = "merchant_id";
    }
}
