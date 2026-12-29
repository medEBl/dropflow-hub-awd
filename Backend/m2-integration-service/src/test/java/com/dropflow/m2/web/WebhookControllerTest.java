package com.dropflow.m2.web;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.MockMvc;

import com.dropflow.m2.config.AuthErrorHandlers;
import com.dropflow.m2.config.SecurityConfig;
import com.dropflow.m2.domain.Platform;
import com.dropflow.m2.domain.RawOrder;
import com.dropflow.m2.domain.Shop;
import com.dropflow.m2.service.WebhookService;

/** Contrat HTTP du webhook, sécurité activée (comme en production). */
@WebMvcTest(WebhookController.class)
@Import({SecurityConfig.class, AuthErrorHandlers.class, ApiExceptionHandler.class})
class WebhookControllerTest {

    private static final UUID SHOP_ID = UUID.randomUUID();
    private static final String BODY = "{\"id\":5847291038742}";

    @Autowired
    private MockMvc mvc;

    @MockitoBean
    private WebhookService webhookService;

    @MockitoBean
    private JwtDecoder jwtDecoder;

    @Test
    void acceptsANewWebhookWithoutJwtAndAnswers202() throws Exception {
        when(webhookService.receive(eq(SHOP_ID), any(), any())).thenReturn(new WebhookService.Result(rawOrder(), false));

        mvc.perform(post("/api/webhooks/{shopId}/orders", SHOP_ID).contentType(MediaType.APPLICATION_JSON).content(BODY))
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.externalOrderId").value("5847291038742"))
                .andExpect(jsonPath("$.status").value("RECEIVED"))
                .andExpect(jsonPath("$.duplicate").value(false));
    }

    @Test
    void answers200ForADuplicate() throws Exception {
        when(webhookService.receive(eq(SHOP_ID), any(), any())).thenReturn(new WebhookService.Result(rawOrder(), true));

        mvc.perform(post("/api/webhooks/{shopId}/orders", SHOP_ID).contentType(MediaType.APPLICATION_JSON).content(BODY))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.duplicate").value(true));
    }

    @Test
    void answers401WhenTheSignatureIsWrong() throws Exception {
        when(webhookService.receive(eq(SHOP_ID), any(), any()))
                .thenThrow(new ApiExceptions.InvalidSignature("Signature X-Shopify-Hmac-Sha256 absente ou invalide"));

        mvc.perform(post("/api/webhooks/{shopId}/orders", SHOP_ID).contentType(MediaType.APPLICATION_JSON).content(BODY))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.title").value("Signature du webhook refusée"));
    }

    @Test
    void answers404ForAnUnknownShop() throws Exception {
        when(webhookService.receive(eq(SHOP_ID), any(), any())).thenThrow(new ApiExceptions.NotFound("Boutique introuvable"));

        mvc.perform(post("/api/webhooks/{shopId}/orders", SHOP_ID).contentType(MediaType.APPLICATION_JSON).content(BODY))
                .andExpect(status().isNotFound());
    }

    @Test
    void shopManagementStillRequiresAJwt() throws Exception {
        mvc.perform(get("/api/integrations/shops")).andExpect(status().isUnauthorized());
    }

    private static RawOrder rawOrder() {
        Shop shop = new Shop("Dropflow Tunis", Platform.SHOPIFY, "dropflow-tunis.myshopify.com", "secret", null);
        ReflectionTestUtils.setField(shop, "id", SHOP_ID);
        RawOrder raw = new RawOrder(shop, "5847291038742", BODY);
        ReflectionTestUtils.setField(raw, "id", UUID.randomUUID());
        return raw;
    }
}
