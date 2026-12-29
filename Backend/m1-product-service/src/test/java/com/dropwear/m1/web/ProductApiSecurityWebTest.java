package com.dropwear.m1.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasItem;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Arrays;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.autoconfigure.web.servlet.MockMvcPrint;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import com.dropwear.m1.config.M1Properties;
import com.dropwear.m1.config.SecurityConfig;
import com.dropwear.m1.security.AuthErrorHandlers;
import com.dropwear.m1.domain.Product;
import com.dropwear.m1.domain.ProductStatus;
import com.dropwear.m1.domain.ProductVariant;
import com.dropwear.m1.domain.ReservationStatus;
import com.dropwear.m1.domain.StockReservation;
import com.dropwear.m1.exception.InsufficientStockException;
import com.dropwear.m1.exception.NotFoundException;
import com.dropwear.m1.security.Actor;
import com.dropwear.m1.security.ActorResolver;
import com.dropwear.m1.service.DeductionService;
import com.dropwear.m1.service.ProductService;
import com.dropwear.m1.service.ReservationService;
import com.dropwear.m1.service.StockAdminService;
import com.dropwear.m1.web.dto.StockDtos.DeductResponse;

/**
 * Contrat REST et matrice des rôles, sans base ni broker (services mockés, vraie chaîne Spring Security + @PreAuthorize
 * + gestion d'erreurs). Les comportements métier sont vérifiés par les tests d'intégration (*IT).
 */
@WebMvcTest(controllers = {ProductController.class, StockController.class})
@AutoConfigureMockMvc(print = MockMvcPrint.NONE)
@Import({SecurityConfig.class, AuthErrorHandlers.class, ApiExceptionHandler.class, ActorResolver.class, M1Properties.class})
class ProductApiSecurityWebTest {

    @Autowired MockMvc mvc;
    @MockitoBean ProductService productService;
    @MockitoBean ReservationService reservationService;
    @MockitoBean DeductionService deductionService;
    @MockitoBean StockAdminService stockAdminService;
    @MockitoBean JwtDecoder jwtDecoder;

    private static RequestPostProcessor as(String subject, String... roles) {
        return jwt().jwt(j -> j.subject(subject))
                .authorities(Arrays.stream(roles).map(r -> new SimpleGrantedAuthority("ROLE_" + r))
                        .toArray(GrantedAuthority[]::new));
    }

    private static final String NEW_PRODUCT = """
            {"name":"Montre","variants":[{"sku":"WATCH-BLK-PRO","wholesalePrice":129.9,"initialStock":100}]}""";

    private static Product product() {
        ProductVariant v = new ProductVariant();
        v.setSku("WATCH-BLK-PRO");
        v.setWholesalePrice(new BigDecimal("129.9"));
        v.setAvailableStock(100);
        v.setPhysicalStock(100);
        v.setActive(true);
        Product p = new Product();
        p.setId("prd_901");
        p.setSupplierId("sup_1");
        p.setName("Montre");
        p.setStatus(ProductStatus.ACTIVE);
        p.setCurrency("TND");
        p.setVariants(List.of(v));
        return p;
    }

    private static StockReservation reservation() {
        StockReservation r = new StockReservation();
        r.setId("res_77");
        r.setProductId("prd_901");
        r.setVariantSku("WATCH-BLK-PRO");
        r.setMerchantId("merch_42");
        r.setReservedQty(50);
        r.setRemainingQty(50);
        r.setStatus(ReservationStatus.ACTIVE);
        r.setCreatedAt(Instant.parse("2026-11-12T09:15:00Z"));
        r.setExpiresAt(Instant.parse("2026-11-14T09:15:00Z"));
        return r;
    }

    // ---------------------------------------------------------------- authentification

    @Test
    void requestsWithoutTokenAreRejectedWith401() throws Exception {
        mvc.perform(get("/api/products")).andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHORIZED"))
                .andExpect(jsonPath("$.instance").value("/api/products"));
        mvc.perform(post("/api/products").contentType(MediaType.APPLICATION_JSON).content(NEW_PRODUCT))
                .andExpect(status().isUnauthorized());
        verifyNoInteractions(productService);
    }

    // ---------------------------------------------------------------- POST /api/products

    @Test
    void supplierPublishesAProductAndGets201WithLocation() throws Exception {
        when(productService.create(any(Actor.class), any())).thenReturn(product());

        mvc.perform(post("/api/products").with(as("sup_1", "SUPPLIER"))
                        .contentType(MediaType.APPLICATION_JSON).content(NEW_PRODUCT))
                .andExpect(status().isCreated())
                .andExpect(header().string("Location", "/api/products/prd_901"))
                .andExpect(jsonPath("$.id").value("prd_901"))
                .andExpect(jsonPath("$.variants[0].sku").value("WATCH-BLK-PRO"));

        ArgumentCaptor<Actor> actor = ArgumentCaptor.forClass(Actor.class);
        verify(productService).create(actor.capture(), any());
        assertThat(actor.getValue().supplierId()).isEqualTo("sup_1");    // identité issue du JWT
        assertThat(actor.getValue().isSupplier()).isTrue();
    }

    @Test
    void invalidProductPayloadReturns400WithTheFieldErrors() throws Exception {
        mvc.perform(post("/api/products").with(as("sup_1", "SUPPLIER"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"\",\"variants\":[{\"sku\":\"x y\",\"wholesalePrice\":-5}]}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
                .andExpect(jsonPath("$.errors", hasItem("name : must not be blank")));
        verifyNoInteractions(productService);
    }

    @Test
    void malformedJsonReturns400() throws Exception {
        mvc.perform(post("/api/products").with(as("sup_1", "SUPPLIER"))
                        .contentType(MediaType.APPLICATION_JSON).content("{ pas du json"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("MALFORMED_REQUEST"));
    }

    @Test
    void merchantsCannotPublishProducts() throws Exception {
        mvc.perform(post("/api/products").with(as("merch_42", "MERCHANT"))
                        .contentType(MediaType.APPLICATION_JSON).content(NEW_PRODUCT))
                .andExpect(status().isForbidden());
        verifyNoInteractions(productService);
    }

    // ---------------------------------------------------------------- GET

    @Test
    void getUnknownProductReturns404() throws Exception {
        when(productService.get(any(Actor.class), eq("prd_missing"))).thenThrow(NotFoundException.product("prd_missing"));

        mvc.perform(get("/api/products/prd_missing").with(as("merch_42", "MERCHANT")))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").exists());
    }

    @Test
    void everyBusinessRoleCanReadTheCatalogue() throws Exception {
        when(productService.get(any(Actor.class), eq("prd_901"))).thenReturn(product());
        for (String role : new String[] {"SUPPLIER", "MERCHANT", "ADMIN", "SERVICE"}) {
            mvc.perform(get("/api/products/prd_901").with(as("u-" + role, role)))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.id").value("prd_901"));
        }
        mvc.perform(get("/api/products/prd_901").with(as("client-1", "CLIENT"))).andExpect(status().isForbidden());
    }

    // ---------------------------------------------------------------- POST /{id}/reserve

    private static final String RESERVE = """
            {"merchantId":"merch_42","variantSku":"WATCH-BLK-PRO","reservedQty":50,"durationHours":48}""";

    @Test
    void merchantReservesStockAndGets201WithReservationIdAndActiveStatus() throws Exception {
        when(reservationService.reserve(any(Actor.class), eq("prd_901"), any(), any()))
                .thenReturn(new ReservationService.ReservationResult(reservation(), false));

        mvc.perform(post("/api/products/prd_901/reserve").with(as("merch_42", "MERCHANT"))
                        .contentType(MediaType.APPLICATION_JSON).content(RESERVE))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.reservationId").value("res_77"))
                .andExpect(jsonPath("$.status").value("ACTIVE"));
    }

    @Test
    void insufficientStockReturns409WithTheAvailableQuantity() throws Exception {
        when(reservationService.reserve(any(Actor.class), anyString(), any(), any()))
                .thenThrow(new InsufficientStockException("WATCH-BLK-PRO", 50, 8));

        mvc.perform(post("/api/products/prd_901/reserve").with(as("merch_42", "MERCHANT"))
                        .contentType(MediaType.APPLICATION_JSON).content(RESERVE))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("INSUFFICIENT_STOCK"))
                .andExpect(jsonPath("$.availableStock").value(8));
    }

    @Test
    void invalidReservationQuantityReturns400() throws Exception {
        mvc.perform(post("/api/products/prd_901/reserve").with(as("merch_42", "MERCHANT"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"variantSku\":\"WATCH-BLK-PRO\",\"reservedQty\":0}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
        verifyNoInteractions(reservationService);
    }

    @Test
    void suppliersCannotReserveStock() throws Exception {
        mvc.perform(post("/api/products/prd_901/reserve").with(as("sup_1", "SUPPLIER"))
                        .contentType(MediaType.APPLICATION_JSON).content(RESERVE))
                .andExpect(status().isForbidden());
        verifyNoInteractions(reservationService);
    }

    // ---------------------------------------------------------------- PUT /{id}/deduct

    private static final String DEDUCT = """
            {"orderId":"ord_9","variantSku":"WATCH-BLK-PRO","quantity":2,"reservationId":"res_77"}""";

    @Test
    void internalServiceDeductsStockAndGets200() throws Exception {
        when(deductionService.deduct(any(Actor.class), eq("prd_901"), any()))
                .thenReturn(new DeductResponse("prd_901", "WATCH-BLK-PRO", "ord_9", 2, "RESERVATION", "res_77", false, 98, 48, 50));

        mvc.perform(put("/api/products/prd_901/deduct").with(as("order-service", "SERVICE"))
                        .contentType(MediaType.APPLICATION_JSON).content(DEDUCT))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.duplicate").value(false))
                .andExpect(jsonPath("$.availableStock").value(50));
    }

    @Test
    void deductIsReservedToInternalServicesAndAdmins() throws Exception {
        for (String role : new String[] {"MERCHANT", "SUPPLIER", "CLIENT"}) {
            mvc.perform(put("/api/products/prd_901/deduct").with(as("u", role))
                            .contentType(MediaType.APPLICATION_JSON).content(DEDUCT))
                    .andExpect(status().isForbidden());
        }
        verifyNoInteractions(deductionService);
    }

    @Test
    void deductOnInsufficientStockReturns409() throws Exception {
        when(deductionService.deduct(any(Actor.class), anyString(), any()))
                .thenThrow(new InsufficientStockException("WATCH-BLK-PRO", 2, 1));

        mvc.perform(put("/api/products/prd_901/deduct").with(as("order-service", "SERVICE"))
                        .contentType(MediaType.APPLICATION_JSON).content(DEDUCT))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("INSUFFICIENT_STOCK"));
    }

    @Test
    void actuatorHealthIsPublic() throws Exception {
        // l'accès anonyme à /actuator/health n'est pas intercepté par la sécurité (404 si l'actuator n'est pas dans la tranche web)
        int status = mvc.perform(get("/actuator/health")).andReturn().getResponse().getStatus();
        assertThat(status).isNotEqualTo(401).isNotEqualTo(403);
    }
}
