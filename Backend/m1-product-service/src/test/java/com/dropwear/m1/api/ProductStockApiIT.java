package com.dropwear.m1.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.hamcrest.Matchers.hasItems;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Duration;
import java.time.Instant;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MvcResult;

import com.dropwear.m1.domain.ProductVariant;
import com.dropwear.m1.domain.ReservationStatus;
import com.dropwear.m1.domain.StockReservation;
import com.dropwear.m1.support.AbstractIntegrationTest;

/** API REST complète contre MongoDB réel : catalogue, réservation, déduction, annulation, expiration, réapprovisionnement. */
class ProductStockApiIT extends AbstractIntegrationTest {

    private static final String SKU = "WATCH-BLK-PRO";

    private String reserveBody(String merchantId, int qty) {
        return "{\"merchantId\":\"%s\",\"variantSku\":\"%s\",\"reservedQty\":%d,\"durationHours\":48}".formatted(merchantId, SKU, qty);
    }

    private MvcResult reserve(String productId, String merchantId, int qty) throws Exception {
        return mvc.perform(post("/api/products/" + productId + "/reserve").with(merchant(merchantId))
                .contentType(MediaType.APPLICATION_JSON).content(reserveBody(merchantId, qty))).andReturn();
    }

    private String reserveOk(String productId, String merchantId, int qty) throws Exception {
        MvcResult result = reserve(productId, merchantId, qty);
        assertThat(result.getResponse().getStatus()).as(result.getResponse().getContentAsString()).isEqualTo(201);
        return body(result).get("reservationId").asText();
    }

    // ---------------------------------------------------------------------------------------- publication

    @Test
    @DisplayName("POST /api/products : 201, supplierId dérivé du JWT, stock initial et journal de mouvements")
    void supplierPublishesAProduct() throws Exception {
        MvcResult result = mvc.perform(post("/api/products").with(supplier("sup_1"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name":"Montre connectée","brand":"Dropflow","category":"watches","currency":"TND",
                                 "variants":[{"sku":"watch-blk-pro","wholesalePrice":129.900,"initialStock":100,"lowStockThreshold":10}]}"""))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.supplierId").value("sup_1"))
                .andExpect(jsonPath("$.status").value("ACTIVE"))
                .andExpect(jsonPath("$.variants[0].sku").value(SKU))                 // SKU normalisé en majuscules
                .andExpect(jsonPath("$.variants[0].physicalStock").value(100))
                .andExpect(jsonPath("$.variants[0].availableStock").value(100))
                .andReturn();
        String id = body(result).get("id").asText();

        ProductVariant v = variant(id, SKU);
        assertThat(v.getWholesalePrice()).isEqualByComparingTo("129.900");
        assertThat(v.getReservedStock()).isZero();

        mvc.perform(get("/api/products/" + id + "/movements").with(supplier("sup_1")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].type").value("INITIAL_STOCK"))
                .andExpect(jsonPath("$.content[0].quantity").value(100));
    }

    @Test
    @DisplayName("DELETE /api/products/{id} : propriétaire seulement, jamais en vente ni avec du stock réservé ou commandé")
    void deletingAProduct() throws Exception {
        String id = createProduct("sup_1", SKU, 10, 2);
        mvc.perform(delete("/api/products/" + id).with(supplier("sup_1")))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("PRODUCT_STILL_ACTIVE"));

        String reservation = reserveOk(id, "mrc_1", 2);
        mvc.perform(patch("/api/products/" + id + "/status").with(supplier("sup_1"))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"status\":\"ARCHIVED\"}"))
                .andExpect(status().isOk());
        mvc.perform(delete("/api/products/" + id).with(supplier("sup_1")))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("PRODUCT_HAS_RESERVATIONS"));
        mvc.perform(delete("/api/products/" + id).with(supplier("sup_2"))).andExpect(status().isForbidden());
        mvc.perform(delete("/api/products/" + id).with(merchant("mrc_1"))).andExpect(status().isForbidden());

        mvc.perform(delete("/api/products/" + id + "/reservations/" + reservation).with(merchant("mrc_1")))
                .andExpect(status().is2xxSuccessful());
        mvc.perform(delete("/api/products/" + id).with(supplier("sup_1"))).andExpect(status().isNoContent());
        mvc.perform(get("/api/products/" + id).with(supplier("sup_1"))).andExpect(status().isNotFound());
    }

    @Test
    @DisplayName("Les métriques ne sont pas publiques sur le port de l'API")
    void metricsNeedATokenOnTheApiPort() throws Exception {
        mvc.perform(get("/actuator/prometheus")).andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("imageUrl : lien http(s) facultatif, modifiable, retiré par une chaîne vide, javascript: / espaces refusés")
    void productImageUrlIsOptionalValidatedAndEditable() throws Exception {
        String url = "https://cdn.example.com/montre.jpg";
        MvcResult created = mvc.perform(post("/api/products").with(supplier("sup_1"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Montre\",\"imageUrl\":\"" + url + "\","
                                + "\"variants\":[{\"sku\":\"IMG-1\",\"wholesalePrice\":10}]}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.imageUrl").value(url))
                .andReturn();
        String id = body(created).get("id").asText();

        // la fiche produit expose le lien aussi à un marchand (ce n'est pas une donnée interne)
        mvc.perform(get("/api/products/" + id).with(merchant("mrc_1")))
                .andExpect(status().isOk()).andExpect(jsonPath("$.imageUrl").value(url));

        // un produit créé sans image n'en a pas (champ absent ou null, jamais une chaîne vide)
        String withoutImage = createProduct("sup_1", "IMG-2", 5, 1);
        mvc.perform(get("/api/products/" + withoutImage).with(supplier("sup_1")))
                .andExpect(status().isOk()).andExpect(jsonPath("$.imageUrl").doesNotExist());

        // liens refusés : autre schéma, espace dans le lien, trop long
        for (String bad : new String[] {"javascript:alert(1)", "ftp://x/y.jpg", "https://x/a b.jpg", "https://x/" + "a".repeat(2000)}) {
            mvc.perform(put("/api/products/" + id).with(supplier("sup_1")).contentType(MediaType.APPLICATION_JSON)
                            .content("{\"imageUrl\":\"" + bad + "\"}"))
                    .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
        }

        // modification, puis retrait par une chaîne vide ; omettre le champ ne touche pas à l'image
        String newUrl = "http://img.example.com/v2.png";
        mvc.perform(put("/api/products/" + id).with(supplier("sup_1")).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"imageUrl\":\"" + newUrl + "\"}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.imageUrl").value(newUrl));
        mvc.perform(put("/api/products/" + id).with(supplier("sup_1")).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Montre bis\"}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.imageUrl").value(newUrl));
        mvc.perform(put("/api/products/" + id).with(supplier("sup_1")).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"imageUrl\":\"\"}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.imageUrl").doesNotExist());
    }

    @Test
    void supplierCannotPublishOnBehalfOfAnotherSupplier() throws Exception {
        mvc.perform(post("/api/products").with(supplier("sup_1")).contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name":"x","supplierId":"sup_2","variants":[{"sku":"AAA-1","wholesalePrice":10}]}"""))
                .andExpect(status().isForbidden());
    }

    @Test
    void adminMustNameTheSupplier() throws Exception {
        mvc.perform(post("/api/products").with(admin()).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"x\",\"variants\":[{\"sku\":\"AAA-1\",\"wholesalePrice\":10}]}"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("SUPPLIER_ID_REQUIRED"));
        mvc.perform(post("/api/products").with(admin()).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"x\",\"supplierId\":\"sup_9\",\"variants\":[{\"sku\":\"AAA-1\",\"wholesalePrice\":10}]}"))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.supplierId").value("sup_9"));
    }

    @Test
    void duplicateSkuIsRejectedWith409() throws Exception {
        createProduct("sup_1", SKU, 10, 2);
        mvc.perform(post("/api/products").with(supplier("sup_2")).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"autre\",\"variants\":[{\"sku\":\"watch-blk-pro\",\"wholesalePrice\":10}]}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("SKU_ALREADY_EXISTS"));
    }

    @Test
    void invalidPayloadsAreRejectedWith400() throws Exception {
        for (String invalid : new String[] {
                "{\"name\":\"\",\"variants\":[]}",
                "{\"name\":\"x\",\"variants\":[{\"sku\":\"bad sku!\",\"wholesalePrice\":10}]}",
                "{\"name\":\"x\",\"variants\":[{\"sku\":\"OK-1\",\"wholesalePrice\":-1}]}",
                "{\"name\":\"x\",\"variants\":[{\"sku\":\"OK-1\",\"wholesalePrice\":10,\"initialStock\":-5}]}",
                "{\"name\":\"x\",\"variants\":[{\"sku\":\"OK-1\",\"wholesalePrice\":10},{\"sku\":\"ok-1\",\"wholesalePrice\":11}]}"}) {
            mvc.perform(post("/api/products").with(supplier("sup_1")).contentType(MediaType.APPLICATION_JSON).content(invalid))
                    .andExpect(status().isBadRequest());
        }
    }

    // ---------------------------------------------------------------------------------------- consultation

    @Test
    void getByIdAndBySkuForMerchantsHideInternalCounters() throws Exception {
        String id = createProduct("sup_1", SKU, 100, 10);

        mvc.perform(get("/api/products/" + id).with(merchant("merch_42")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.variants[0].wholesalePrice").value(129.9))
                .andExpect(jsonPath("$.variants[0].availableStock").value(100))
                .andExpect(jsonPath("$.variants[0].physicalStock").doesNotExist())
                .andExpect(jsonPath("$.variants[0].reservedStock").doesNotExist());

        mvc.perform(get("/api/products/sku/watch-blk-pro").with(service()))              // M2 : vérification de SKU
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.productId").value(id))
                .andExpect(jsonPath("$.sku").value(SKU))
                .andExpect(jsonPath("$.wholesalePrice").value(129.9));

        mvc.perform(get("/api/products/prd_missing").with(merchant("merch_42"))).andExpect(status().isNotFound());
        mvc.perform(get("/api/products/sku/NOPE-1").with(service())).andExpect(status().isNotFound());
    }

    @Test
    void ownerSupplierSeesPhysicalAndReservedStock() throws Exception {
        String id = createProduct("sup_1", SKU, 100, 10);
        reserveOk(id, "merch_42", 30);

        mvc.perform(get("/api/products/" + id).with(supplier("sup_1")))
                .andExpect(jsonPath("$.variants[0].physicalStock").value(100))
                .andExpect(jsonPath("$.variants[0].reservedStock").value(30))
                .andExpect(jsonPath("$.variants[0].availableStock").value(70));
    }

    @Test
    void listIsPaginatedFilteredAndHidesDraftProductsFromMerchants() throws Exception {
        for (int i = 1; i <= 5; i++) {
            mvc.perform(post("/api/products").with(supplier("sup_1")).contentType(MediaType.APPLICATION_JSON)
                            .content("""
                                    {"name":"Produit %d","category":"%s","variants":[{"sku":"SKU-%d","wholesalePrice":%d,"initialStock":%d}]}"""
                                    .formatted(i, i <= 3 ? "watches" : "bags", i, i * 10, i == 5 ? 0 : 20)))
                    .andExpect(status().isCreated());
        }
        mvc.perform(post("/api/products").with(supplier("sup_2")).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Brouillon\",\"publish\":false,\"variants\":[{\"sku\":\"DRAFT-1\",\"wholesalePrice\":5}]}"))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.status").value("DRAFT"));

        mvc.perform(get("/api/products?size=2&page=1").with(merchant("m1")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content", hasSize(2)))
                .andExpect(jsonPath("$.page").value(1))
                .andExpect(jsonPath("$.totalElements").value(5))                // le brouillon n'est pas listé
                .andExpect(jsonPath("$.totalPages").value(3));
        mvc.perform(get("/api/products?category=watches").with(merchant("m1")))
                .andExpect(jsonPath("$.totalElements").value(3));
        mvc.perform(get("/api/products?minPrice=25&maxPrice=45").with(merchant("m1")))
                .andExpect(jsonPath("$.totalElements").value(2));               // SKU-3 (30) et SKU-4 (40)
        mvc.perform(get("/api/products?inStock=true").with(merchant("m1")))
                .andExpect(jsonPath("$.totalElements").value(4));               // SKU-5 a un stock nul
        mvc.perform(get("/api/products?q=produit 2").with(merchant("m1")))
                .andExpect(jsonPath("$.totalElements").value(1));
        mvc.perform(get("/api/products?supplierId=sup_2&status=DRAFT").with(merchant("m1")))
                .andExpect(status().isForbidden());                              // un marchand ne liste pas les brouillons
        mvc.perform(get("/api/products?supplierId=sup_2&status=DRAFT").with(admin()))
                .andExpect(jsonPath("$.totalElements").value(1));
        mvc.perform(get("/api/products?size=1000").with(merchant("m1"))).andExpect(status().isBadRequest());
    }

    // ---------------------------------------------------------------------------------------- réservation

    @Test
    @DisplayName("POST /reserve : 201 {reservationId, status:ACTIVE} et stock partagé verrouillé (exemple de la présentation)")
    void reserveLocksSharedStock() throws Exception {
        String id = createProduct("sup_1", SKU, 100, 10);

        mvc.perform(post("/api/products/" + id + "/reserve").with(merchant("merch_42")).contentType(MediaType.APPLICATION_JSON)
                        .content(reserveBody("merch_42", 50)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.reservationId").exists())
                .andExpect(jsonPath("$.status").value("ACTIVE"))
                .andExpect(jsonPath("$.reservedQty").value(50));

        ProductVariant v = variant(id, SKU);
        assertThat(v.getPhysicalStock()).isEqualTo(100);
        assertThat(v.getReservedStock()).isEqualTo(50);
        assertThat(v.getAvailableStock()).isEqualTo(50);
        assertStockConsistent(id, SKU);
    }

    @Test
    void reserveWithoutMerchantIdUsesTheAuthenticatedIdentity() throws Exception {
        String id = createProduct("sup_1", SKU, 100, 10);
        MvcResult result = mvc.perform(post("/api/products/" + id + "/reserve").with(merchant("merch_42"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"variantSku\":\"" + SKU + "\",\"reservedQty\":5}"))
                .andExpect(status().isCreated()).andReturn();
        StockReservation r = mongo.findById(body(result).get("reservationId").asText(), StockReservation.class);
        assertThat(r.getMerchantId()).isEqualTo("merch_42");
        assertThat(r.getSupplierId()).isEqualTo("sup_1");
        assertThat(Duration.between(Instant.now(), r.getExpiresAt()).toHours()).isBetween(46L, 48L);   // défaut : 48 h
    }

    @Test
    void reserveMoreThanAvailableReturns409AndDoesNotTouchTheStock() throws Exception {
        String id = createProduct("sup_1", SKU, 8, 2);

        mvc.perform(post("/api/products/" + id + "/reserve").with(merchant("merch_42")).contentType(MediaType.APPLICATION_JSON)
                        .content(reserveBody("merch_42", 50)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("INSUFFICIENT_STOCK"))
                .andExpect(jsonPath("$.availableStock").value(8));

        assertThat(variant(id, SKU).getAvailableStock()).isEqualTo(8);
        assertThat(mongo.count(new Query(), StockReservation.class)).isZero();
    }

    @Test
    void merchantCannotReserveInTheNameOfAnotherMerchant() throws Exception {
        String id = createProduct("sup_1", SKU, 100, 10);
        mvc.perform(post("/api/products/" + id + "/reserve").with(merchant("merch_42")).contentType(MediaType.APPLICATION_JSON)
                        .content(reserveBody("merch_99", 5)))
                .andExpect(status().isForbidden());
        mvc.perform(post("/api/products/" + id + "/reserve").with(supplier("sup_1")).contentType(MediaType.APPLICATION_JSON)
                        .content(reserveBody("merch_42", 5)))
                .andExpect(status().isForbidden());
    }

    @Test
    void reserveUnknownProductOrSkuReturns404AndInactiveProductReturns409() throws Exception {
        String id = createProduct("sup_1", SKU, 100, 10);
        mvc.perform(post("/api/products/prd_missing/reserve").with(merchant("m")).contentType(MediaType.APPLICATION_JSON)
                .content(reserveBody("m", 1))).andExpect(status().isNotFound());
        mvc.perform(post("/api/products/" + id + "/reserve").with(merchant("m")).contentType(MediaType.APPLICATION_JSON)
                .content("{\"variantSku\":\"NOPE-1\",\"reservedQty\":1}")).andExpect(status().isNotFound());

        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch("/api/products/" + id + "/status")
                        .with(supplier("sup_1")).contentType(MediaType.APPLICATION_JSON).content("{\"status\":\"ARCHIVED\"}"))
                .andExpect(status().isOk());
        mvc.perform(post("/api/products/" + id + "/reserve").with(merchant("m")).contentType(MediaType.APPLICATION_JSON)
                .content(reserveBody("m", 1))).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("PRODUCT_NOT_ACTIVE"));
    }

    @Test
    void sameIdempotencyKeyReplaysTheReservationWithoutLockingTwice() throws Exception {
        String id = createProduct("sup_1", SKU, 100, 10);
        MvcResult first = mvc.perform(post("/api/products/" + id + "/reserve").with(merchant("merch_42"))
                        .header("Idempotency-Key", "req-1").contentType(MediaType.APPLICATION_JSON).content(reserveBody("merch_42", 20)))
                .andExpect(status().isCreated()).andReturn();
        MvcResult replay = mvc.perform(post("/api/products/" + id + "/reserve").with(merchant("merch_42"))
                        .header("Idempotency-Key", "req-1").contentType(MediaType.APPLICATION_JSON).content(reserveBody("merch_42", 20)))
                .andExpect(status().isOk()).andReturn();

        assertThat(body(replay).get("reservationId").asText()).isEqualTo(body(first).get("reservationId").asText());
        assertThat(variant(id, SKU).getReservedStock()).isEqualTo(20);
        assertThat(mongo.count(new Query(), StockReservation.class)).isEqualTo(1);
    }

    // ---------------------------------------------------------------------------------------- déduction

    @Test
    @DisplayName("PUT /deduct : 200, consomme la réservation ; rejeu de la même commande = idempotent")
    void deductConsumesTheReservationAndIsIdempotent() throws Exception {
        String id = createProduct("sup_1", SKU, 100, 10);
        String reservationId = reserveOk(id, "merch_42", 50);
        String deduct = "{\"orderId\":\"ord_9\",\"variantSku\":\"%s\",\"quantity\":20,\"reservationId\":\"%s\"}".formatted(SKU, reservationId);

        mvc.perform(put("/api/products/" + id + "/deduct").with(service()).contentType(MediaType.APPLICATION_JSON).content(deduct))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.source").value("RESERVATION"))
                .andExpect(jsonPath("$.duplicate").value(false))
                .andExpect(jsonPath("$.physicalStock").value(80))
                .andExpect(jsonPath("$.reservedStock").value(30))
                .andExpect(jsonPath("$.availableStock").value(50));

        mvc.perform(put("/api/products/" + id + "/deduct").with(service()).contentType(MediaType.APPLICATION_JSON).content(deduct))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.duplicate").value(true))
                .andExpect(jsonPath("$.physicalStock").value(80));              // rien n'a été déduit une seconde fois

        StockReservation r = mongo.findById(reservationId, StockReservation.class);
        assertThat(r.getConsumedQty()).isEqualTo(20);
        assertThat(r.getRemainingQty()).isEqualTo(30);
        assertThat(r.getStatus()).isEqualTo(ReservationStatus.ACTIVE);
        assertStockConsistent(id, SKU);
    }

    @Test
    void fullyConsumedReservationBecomesConsumed() throws Exception {
        String id = createProduct("sup_1", SKU, 100, 10);
        String reservationId = reserveOk(id, "merch_42", 10);
        mvc.perform(put("/api/products/" + id + "/deduct").with(service()).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"orderId\":\"ord_1\",\"variantSku\":\"%s\",\"quantity\":10,\"reservationId\":\"%s\"}".formatted(SKU, reservationId)))
                .andExpect(status().isOk());

        assertThat(mongo.findById(reservationId, StockReservation.class).getStatus()).isEqualTo(ReservationStatus.CONSUMED);
        // plus de quota : une autre commande sur la même réservation est refusée
        mvc.perform(put("/api/products/" + id + "/deduct").with(service()).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"orderId\":\"ord_2\",\"variantSku\":\"%s\",\"quantity\":1,\"reservationId\":\"%s\"}".formatted(SKU, reservationId)))
                .andExpect(status().isConflict());
        assertStockConsistent(id, SKU);
    }

    @Test
    void deductWithoutReservationIdUsesTheMerchantsOldestReservationThenSharedStock() throws Exception {
        String id = createProduct("sup_1", SKU, 100, 10);
        String reservationId = reserveOk(id, "merch_42", 10);

        mvc.perform(put("/api/products/" + id + "/deduct").with(service()).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"orderId\":\"ord_1\",\"merchantId\":\"merch_42\",\"variantSku\":\"%s\",\"quantity\":4}".formatted(SKU)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.source").value("RESERVATION"))
                .andExpect(jsonPath("$.reservationId").value(reservationId));

        mvc.perform(put("/api/products/" + id + "/deduct").with(service()).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"orderId\":\"ord_2\",\"merchantId\":\"merch_77\",\"variantSku\":\"%s\",\"quantity\":5}".formatted(SKU)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.source").value("SHARED_STOCK"))
                .andExpect(jsonPath("$.physicalStock").value(91))
                .andExpect(jsonPath("$.reservedStock").value(6))                // 10 réservées - 4 consommées
                .andExpect(jsonPath("$.availableStock").value(85));
        assertStockConsistent(id, SKU);
    }

    @Test
    void deductBeyondTheAvailableStockReturns409() throws Exception {
        String id = createProduct("sup_1", SKU, 5, 1);
        mvc.perform(put("/api/products/" + id + "/deduct").with(service()).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"orderId\":\"ord_1\",\"variantSku\":\"%s\",\"quantity\":6}".formatted(SKU)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("INSUFFICIENT_STOCK"));
        assertThat(variant(id, SKU).getPhysicalStock()).isEqualTo(5);
        // la commande refusée peut être rejouée plus tard (le claim a été libéré)
        mvc.perform(put("/api/products/" + id + "/deduct").with(service()).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"orderId\":\"ord_1\",\"variantSku\":\"%s\",\"quantity\":5}".formatted(SKU)))
                .andExpect(status().isOk());
    }

    @Test
    void deductOnAnotherMerchantsReservationIsRejected() throws Exception {
        String id = createProduct("sup_1", SKU, 100, 10);
        String reservationId = reserveOk(id, "merch_42", 10);
        mvc.perform(put("/api/products/" + id + "/deduct").with(service()).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"orderId\":\"ord_1\",\"merchantId\":\"merch_99\",\"variantSku\":\"%s\",\"quantity\":1,\"reservationId\":\"%s\"}"
                                .formatted(SKU, reservationId)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("RESERVATION_MERCHANT_MISMATCH"));
    }

    // ---------------------------------------------------------------------------------------- annulation / expiration

    @Test
    void cancelReleasesTheUnconsumedPartAndIsIdempotent() throws Exception {
        String id = createProduct("sup_1", SKU, 100, 10);
        String reservationId = reserveOk(id, "merch_42", 40);
        mvc.perform(put("/api/products/" + id + "/deduct").with(service()).contentType(MediaType.APPLICATION_JSON)
                .content("{\"orderId\":\"ord_1\",\"variantSku\":\"%s\",\"quantity\":10,\"reservationId\":\"%s\"}".formatted(SKU, reservationId)))
                .andExpect(status().isOk());

        mvc.perform(delete("/api/products/" + id + "/reservations/" + reservationId).with(merchant("merch_42")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CANCELLED"))
                .andExpect(jsonPath("$.releasedQty").value(30))
                .andExpect(jsonPath("$.consumedQty").value(10));
        mvc.perform(delete("/api/products/" + id + "/reservations/" + reservationId).with(merchant("merch_42")))
                .andExpect(status().isOk());                                      // annuler deux fois ne libère pas deux fois

        ProductVariant v = variant(id, SKU);
        assertThat(v.getPhysicalStock()).isEqualTo(90);
        assertThat(v.getReservedStock()).isZero();
        assertThat(v.getAvailableStock()).isEqualTo(90);
        assertStockConsistent(id, SKU);

        mvc.perform(put("/api/products/" + id + "/deduct").with(service()).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"orderId\":\"ord_2\",\"variantSku\":\"%s\",\"quantity\":1,\"reservationId\":\"%s\"}".formatted(SKU, reservationId)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("RESERVATION_NOT_ACTIVE"));
    }

    @Test
    void anotherMerchantCannotCancelOrReadMyReservation() throws Exception {
        String id = createProduct("sup_1", SKU, 100, 10);
        String reservationId = reserveOk(id, "merch_42", 10);
        mvc.perform(delete("/api/products/" + id + "/reservations/" + reservationId).with(merchant("merch_99")))
                .andExpect(status().isForbidden());
        mvc.perform(get("/api/products/" + id + "/reservations/" + reservationId).with(merchant("merch_99")))
                .andExpect(status().isForbidden());
        mvc.perform(get("/api/products/" + id + "/reservations/" + reservationId).with(merchant("merch_42")))
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("ACTIVE"));
    }

    @Test
    @DisplayName("Tâche planifiée : une réservation dont expiresAt est dépassé est libérée automatiquement, une seule fois")
    void expiredReservationsAreReleasedByTheScheduler() throws Exception {
        String id = createProduct("sup_1", SKU, 100, 10);
        String expiring = reserveOk(id, "merch_42", 30);
        String kept = reserveOk(id, "merch_43", 20);
        assertThat(variant(id, SKU).getAvailableStock()).isEqualTo(50);

        mongo.updateFirst(new Query(Criteria.where("_id").is(expiring)),
                new Update().set("expiresAt", Instant.now().minusSeconds(5)), StockReservation.class);

        await().atMost(Duration.ofSeconds(20)).untilAsserted(() ->
                assertThat(mongo.findById(expiring, StockReservation.class).getStatus()).isEqualTo(ReservationStatus.EXPIRED));
        await().atMost(Duration.ofSeconds(10)).untilAsserted(() ->
                assertThat(variant(id, SKU).getAvailableStock()).isEqualTo(80));

        Thread.sleep(2500);                                                       // plusieurs passages de la tâche : pas de double libération
        ProductVariant v = variant(id, SKU);
        assertThat(v.getReservedStock()).isEqualTo(20);
        assertThat(v.getAvailableStock()).isEqualTo(80);
        assertThat(mongo.findById(kept, StockReservation.class).getStatus()).isEqualTo(ReservationStatus.ACTIVE);
        assertThat(mongo.findById(expiring, StockReservation.class).getReleasedQty()).isEqualTo(30);
        assertStockConsistent(id, SKU);

        mvc.perform(get("/api/products/" + id + "/movements?sku=" + SKU).with(supplier("sup_1")))
                .andExpect(jsonPath("$.content[*].type", hasItems("EXPIRATION", "RESERVATION", "INITIAL_STOCK")));
    }

    @Test
    void anExpiredReservationCannotBeConsumedEvenBeforeTheSchedulerRuns() throws Exception {
        String id = createProduct("sup_1", SKU, 100, 10);
        String reservationId = reserveOk(id, "merch_42", 30);
        mongo.updateFirst(new Query(Criteria.where("_id").is(reservationId)),
                new Update().set("expiresAt", Instant.now().minusSeconds(1)), StockReservation.class);

        mvc.perform(put("/api/products/" + id + "/deduct").with(service()).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"orderId\":\"ord_1\",\"variantSku\":\"%s\",\"quantity\":1,\"reservationId\":\"%s\"}".formatted(SKU, reservationId)))
                .andExpect(status().isConflict());
        await().atMost(Duration.ofSeconds(20)).untilAsserted(() -> assertStockConsistent(id, SKU));
    }

    // ---------------------------------------------------------------------------------------- réapprovisionnement

    @Test
    void restockAddsStockAndIsIdempotentByReferenceId() throws Exception {
        String id = createProduct("sup_1", SKU, 10, 2);
        String body = "{\"variantSku\":\"%s\",\"quantity\":25,\"referenceId\":\"return-77\"}".formatted(SKU);

        mvc.perform(put("/api/products/" + id + "/restock").with(supplier("sup_1")).contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.physicalStock").value(35))
                .andExpect(jsonPath("$.duplicate").value(false));
        mvc.perform(put("/api/products/" + id + "/restock").with(service()).contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.physicalStock").value(35))
                .andExpect(jsonPath("$.duplicate").value(true));

        assertThat(variant(id, SKU).getAvailableStock()).isEqualTo(35);
        assertStockConsistent(id, SKU);
    }

    @Test
    void setPhysicalStockCannotGoBelowTheReservedStock() throws Exception {
        String id = createProduct("sup_1", SKU, 100, 10);
        reserveOk(id, "merch_42", 60);
        mvc.perform(put("/api/products/" + id + "/stock").with(supplier("sup_1")).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"variantSku\":\"%s\",\"physicalStock\":50}".formatted(SKU)))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("STOCK_BELOW_RESERVED"));
        mvc.perform(put("/api/products/" + id + "/stock").with(supplier("sup_1")).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"variantSku\":\"%s\",\"physicalStock\":80}".formatted(SKU)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.availableStock").value(20));
        assertStockConsistent(id, SKU);
    }

    // ---------------------------------------------------------------------------------------- autorisations

    @Test
    void aSupplierCanOnlyManageItsOwnProducts() throws Exception {
        String id = createProduct("sup_1", SKU, 100, 10);
        mvc.perform(put("/api/products/" + id + "/restock").with(supplier("sup_2")).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"variantSku\":\"%s\",\"quantity\":5}".formatted(SKU))).andExpect(status().isForbidden());
        mvc.perform(put("/api/products/" + id + "/stock").with(supplier("sup_2")).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"variantSku\":\"%s\",\"physicalStock\":999}".formatted(SKU))).andExpect(status().isForbidden());
        mvc.perform(put("/api/products/" + id).with(supplier("sup_2")).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"piraté\"}")).andExpect(status().isForbidden());
        mvc.perform(get("/api/products/" + id + "/movements").with(supplier("sup_2"))).andExpect(status().isForbidden());
        mvc.perform(put("/api/products/" + id).with(supplier("sup_1")).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Nouveau nom\"}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.name").value("Nouveau nom"));
        assertThat(variant(id, SKU).getPhysicalStock()).isEqualTo(100);
    }

    @Test
    void merchantsCannotCallSupplierOrInternalEndpoints() throws Exception {
        String id = createProduct("sup_1", SKU, 100, 10);
        mvc.perform(put("/api/products/" + id + "/deduct").with(merchant("m")).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"orderId\":\"o\",\"variantSku\":\"%s\",\"quantity\":1}".formatted(SKU))).andExpect(status().isForbidden());
        mvc.perform(put("/api/products/" + id + "/restock").with(merchant("m")).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"variantSku\":\"%s\",\"quantity\":1}".formatted(SKU))).andExpect(status().isForbidden());
        mvc.perform(get("/api/products").with(as("c", "CLIENT"))).andExpect(status().isForbidden());
        mvc.perform(get("/api/products")).andExpect(status().isUnauthorized());
    }

    @Test
    void healthEndpointIsPublicAndUnknownReservationReturns404WithAStableErrorCode() throws Exception {
        mvc.perform(get("/actuator/health")).andExpect(status().isOk()).andExpect(jsonPath("$.status").value("UP"));

        String id = createProduct("sup_1", SKU, 1, 0);
        mvc.perform(get("/api/products/" + id + "/reservations/res_none").with(merchant("m")))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("RESERVATION_NOT_FOUND"));
    }
}
