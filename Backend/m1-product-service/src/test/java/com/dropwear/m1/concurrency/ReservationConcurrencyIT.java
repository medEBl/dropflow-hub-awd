package com.dropwear.m1.concurrency;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.http.MediaType;

import com.dropwear.m1.domain.ProductVariant;
import com.dropwear.m1.domain.ReservationStatus;
import com.dropwear.m1.domain.StockReservation;
import com.dropwear.m1.support.AbstractIntegrationTest;

/**
 * Cohérence du stock sous concurrence (MongoDB réel, requêtes HTTP simultanées) :
 * jamais de survente, jamais de compteur négatif, réservé = somme des restes des réservations actives.
 */
class ReservationConcurrencyIT extends AbstractIntegrationTest {

    private static final String SKU = "WATCH-BLK-PRO";

    /** Lance toutes les tâches en même temps (barrière) et retourne leurs résultats. */
    private <T> List<T> runConcurrently(List<Callable<T>> tasks) throws Exception {
        // un thread par tâche : la barrière de départ exige que TOUTES les tâches soient prêtes avant le « top »
        ExecutorService pool = Executors.newFixedThreadPool(tasks.size());
        CountDownLatch ready = new CountDownLatch(tasks.size());
        CountDownLatch go = new CountDownLatch(1);
        try {
            List<Future<T>> futures = new ArrayList<>();
            for (Callable<T> task : tasks) {
                futures.add(pool.submit(() -> {
                    ready.countDown();
                    go.await();
                    return task.call();
                }));
            }
            assertThat(ready.await(30, TimeUnit.SECONDS)).isTrue();
            go.countDown();
            List<T> results = new ArrayList<>();
            for (Future<T> f : futures) {
                results.add(f.get(60, TimeUnit.SECONDS));
            }
            return results;
        } finally {
            pool.shutdownNow();
        }
    }

    private int reserveStatus(String productId, String merchantId, int qty) throws Exception {
        return mvc.perform(post("/api/products/" + productId + "/reserve").with(merchant(merchantId))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"variantSku\":\"%s\",\"reservedQty\":%d,\"durationHours\":48}".formatted(SKU, qty)))
                .andReturn().getResponse().getStatus();
    }

    @Test
    @DisplayName("Dernière unité : 24 marchands réservent simultanément 1 unité -> exactement 1 succès (201), 23 refus (409)")
    void onlyOneMerchantGetsTheLastUnit() throws Exception {
        String id = createProduct("sup_1", SKU, 1, 0);

        List<Callable<Integer>> tasks = new ArrayList<>();
        for (int i = 0; i < 24; i++) {
            String merchantId = "merch_" + i;
            tasks.add(() -> reserveStatus(id, merchantId, 1));
        }
        List<Integer> statuses = runConcurrently(tasks);

        assertThat(statuses.stream().filter(s -> s == 201).count()).isEqualTo(1);
        assertThat(statuses.stream().filter(s -> s == 409).count()).isEqualTo(23);
        ProductVariant v = variant(id, SKU);
        assertThat(v.getReservedStock()).isEqualTo(1);
        assertThat(v.getAvailableStock()).isZero();
        assertThat(mongo.count(new Query(Criteria.where("productId").is(id)), StockReservation.class)).isEqualTo(1);
        assertStockConsistent(id, SKU);
    }

    @Test
    void neverOversellsWhenDemandExceedsTheStock() throws Exception {
        String id = createProduct("sup_1", SKU, 100, 0);

        List<Callable<Integer>> tasks = new ArrayList<>();
        for (int i = 0; i < 60; i++) {
            String merchantId = "merch_" + i;
            tasks.add(() -> reserveStatus(id, merchantId, 3));      // 60 x 3 = 180 demandés pour 100 en stock
        }
        List<Integer> statuses = runConcurrently(tasks);

        long accepted = statuses.stream().filter(s -> s == 201).count();
        assertThat(accepted).as("33 x 3 = 99 unités, la 34e ne tient plus").isEqualTo(33);
        assertThat(statuses.stream().filter(s -> s == 409).count()).isEqualTo(27);
        ProductVariant v = variant(id, SKU);
        assertThat(v.getReservedStock()).isEqualTo(99);
        assertThat(v.getAvailableStock()).isEqualTo(1);
        assertStockConsistent(id, SKU);
    }

    @Test
    @DisplayName("Même commande déduite 16 fois en parallèle -> une seule déduction effective (idempotence)")
    void concurrentDeductionsOfTheSameOrderApplyOnce() throws Exception {
        String id = createProduct("sup_1", SKU, 50, 0);
        String body = "{\"orderId\":\"ord_dup\",\"variantSku\":\"%s\",\"quantity\":7}".formatted(SKU);

        List<Callable<Integer>> tasks = new ArrayList<>();
        for (int i = 0; i < 16; i++) {
            tasks.add(() -> mvc.perform(put("/api/products/" + id + "/deduct").with(service())
                    .contentType(MediaType.APPLICATION_JSON).content(body)).andReturn().getResponse().getStatus());
        }
        List<Integer> statuses = runConcurrently(tasks);

        // 200 (appliquée ou rejouée) ou 409 DEDUCTION_IN_PROGRESS pour les requêtes arrivées pendant le traitement
        assertThat(statuses).allMatch(s -> s == 200 || s == 409);
        assertThat(statuses.stream().filter(s -> s == 200).count()).isGreaterThanOrEqualTo(1);
        assertThat(variant(id, SKU).getPhysicalStock()).as("une seule déduction de 7").isEqualTo(43);
        assertStockConsistent(id, SKU);
    }

    @Test
    @DisplayName("Annulation, déduction et nouvelles réservations en parallèle : les invariants tiennent et le stock se conserve")
    void mixedOperationsKeepTheStockConsistent() throws Exception {
        String id = createProduct("sup_1", SKU, 200, 0);

        // 20 réservations de 5 unités (100 unités verrouillées), puis chaque réservation subit une course annulation / déduction
        List<String> reservationIds = new ArrayList<>();
        for (int i = 0; i < 20; i++) {
            var result = mvc.perform(post("/api/products/" + id + "/reserve").with(merchant("merch_" + i))
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("{\"variantSku\":\"%s\",\"reservedQty\":5}".formatted(SKU))).andReturn();
            assertThat(result.getResponse().getStatus()).isEqualTo(201);
            reservationIds.add(body(result).get("reservationId").asText());
        }

        AtomicInteger deducted = new AtomicInteger();
        List<Callable<Integer>> tasks = new ArrayList<>();
        for (int i = 0; i < 20; i++) {
            String reservationId = reservationIds.get(i);
            String merchantId = "merch_" + i;
            int order = i;
            tasks.add(() -> {
                int status = mvc.perform(put("/api/products/" + id + "/deduct").with(service())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"orderId\":\"ord_%d\",\"variantSku\":\"%s\",\"quantity\":5,\"reservationId\":\"%s\"}"
                                .formatted(order, SKU, reservationId))).andReturn().getResponse().getStatus();
                if (status == 200) {
                    deducted.incrementAndGet();
                }
                return status;
            });
            tasks.add(() -> mvc.perform(delete("/api/products/" + id + "/reservations/" + reservationId)
                    .with(merchant(merchantId))).andReturn().getResponse().getStatus());
        }
        for (int i = 100; i < 120; i++) {           // + 20 nouvelles réservations concurrentes de 2 unités
            String merchantId = "merch_" + i;
            tasks.add(() -> reserveStatus(id, merchantId, 2));
        }
        List<Integer> statuses = runConcurrently(tasks);
        assertThat(statuses).as("aucune erreur serveur").allMatch(s -> s < 500);

        assertStockConsistent(id, SKU);
        ProductVariant v = variant(id, SKU);
        assertThat(v.getPhysicalStock()).as("conservation : 200 - unités déduites").isEqualTo(200 - 5 * deducted.get());

        for (String reservationId : reservationIds) {
            StockReservation r = mongo.findById(reservationId, StockReservation.class);
            assertThat(r.getConsumedQty() + r.getReleasedQty() + r.getRemainingQty()).as("réservation %s", reservationId)
                    .isEqualTo(r.getReservedQty());
            assertThat(r.getStatus()).isNotEqualTo(ReservationStatus.ACTIVE);       // chaque course a été tranchée
            if (r.getStatus() == ReservationStatus.CONSUMED) {
                assertThat(r.getConsumedQty()).isEqualTo(5);
            } else {
                assertThat(r.getConsumedQty()).isZero();
                assertThat(r.getReleasedQty()).isEqualTo(5);
            }
        }
    }
}
