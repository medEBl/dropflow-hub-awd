package com.dropflow.m2.web;

import static org.hamcrest.Matchers.hasSize;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import com.dropflow.m2.adapter.PlatformAdapter;
import com.dropflow.m2.adapter.PlatformAdapters;
import com.dropflow.m2.config.AuthErrorHandlers;
import com.dropflow.m2.config.SecurityConfig;
import com.dropflow.m2.domain.Platform;
import com.dropflow.m2.domain.RawOrder;
import com.dropflow.m2.domain.Shop;
import com.dropflow.m2.repository.ImportedOrderRepository;
import com.dropflow.m2.repository.IntegrationLogRepository;
import com.dropflow.m2.repository.RawOrderRepository;
import com.dropflow.m2.repository.ShopRepository;
import com.dropflow.m2.service.IntegrationLogService;
import com.dropflow.m2.service.OrderImportService;
import com.dropflow.m2.service.OrderQueryService;
import com.dropflow.m2.service.ShopService;

/** Boutiques : chaque e-commerçant ne touche qu'aux siennes, et une boutique qui a servi n'est jamais effacée. */
@WebMvcTest({ShopController.class, OrderController.class})
@Import({SecurityConfig.class, AuthErrorHandlers.class, ApiExceptionHandler.class, ShopService.class, OrderQueryService.class})
class ShopApiTest {

    private static final UUID ID = UUID.randomUUID();
    private static final UUID ORDER_ID = UUID.randomUUID();
    private static final String SHOP = "/api/integrations/shops/" + ID;
    private static final String EDIT = "{\"name\":\"Nouveau nom\",\"domain\":\"Nouveau.myshopify.com\"}";

    private static final RequestPostProcessor OWNER = user("MERCHANT", "mrc_007");
    private static final RequestPostProcessor OTHER = user("MERCHANT", "mrc_008");
    private static final RequestPostProcessor SUPPORT = user("SUPPORT", null);
    private static final RequestPostProcessor ADMIN = user("ADMIN", null);

    @Autowired private MockMvc mvc;
    @MockitoBean private ShopRepository shops;
    @MockitoBean private RawOrderRepository rawOrders;
    @MockitoBean private ImportedOrderRepository importedOrders;
    @MockitoBean private IntegrationLogRepository logs;
    @MockitoBean private IntegrationLogService logService;
    @MockitoBean private OrderImportService importService;
    @MockitoBean private PlatformAdapters adapters;
    @MockitoBean private JwtDecoder jwtDecoder;

    private Shop shop;

    @BeforeEach
    void aShopOfMerchant7WithOneOrder() {
        shop = new Shop("Dropflow Tunis", Platform.SHOPIFY, "dropflow-tunis.myshopify.com", "secret", "mrc_007");
        ReflectionTestUtils.setField(shop, "id", ID);
        RawOrder raw = new RawOrder(shop, "5847", "{}");
        ReflectionTestUtils.setField(raw, "id", ORDER_ID);
        when(adapters.forPlatform(Platform.SHOPIFY)).thenReturn(mock(PlatformAdapter.class));
        when(shops.findById(ID)).thenReturn(Optional.of(shop));
        when(shops.findByMerchantId("mrc_007")).thenReturn(List.of(shop));
        when(shops.findAll()).thenReturn(List.of(shop));
        when(rawOrders.findById(ORDER_ID)).thenReturn(Optional.of(raw));
    }

    private static RequestPostProcessor user(String role, String merchantId) {
        return jwt().jwt(token -> {
            token.subject("sub-" + role);
            if (merchantId != null) {
                token.claim("merchant_id", merchantId);
            }
        }).authorities(new SimpleGrantedAuthority("ROLE_" + role));
    }

    private static MockHttpServletRequestBuilder edit(String body) {
        return put(SHOP).contentType(MediaType.APPLICATION_JSON).content(body);
    }

    @Test
    void anotherMerchantCannotReadOrChangeTheShopItsOrdersOrItsLogs() throws Exception {
        for (MockHttpServletRequestBuilder request : List.of(
                get(SHOP), get(SHOP + "/orders"), get(SHOP + "/logs"), post(SHOP + "/sync"), edit(EDIT), delete(SHOP),
                patch(SHOP).contentType(MediaType.APPLICATION_JSON).content("{\"active\":false}"),
                get("/api/integrations/orders/" + ORDER_ID))) {
            mvc.perform(request.with(OTHER)).andExpect(status().isNotFound()).andExpect(jsonPath("$.detail").isNotEmpty());
        }
        verify(importService, never()).replayQuarantined(any());
        verify(shops, never()).delete(any());

        mvc.perform(get("/api/integrations/logs").with(OTHER)).andExpect(status().isOk());
        verify(logs, never()).findTop100ByOrderByCreatedAtDesc();
    }

    @Test
    void theOwnerAndTheStaffSeeTheShop() throws Exception {
        for (RequestPostProcessor who : List.of(OWNER, SUPPORT, ADMIN)) {
            mvc.perform(get(SHOP).with(who)).andExpect(status().isOk());
            mvc.perform(get("/api/integrations/shops").with(who)).andExpect(jsonPath("$", hasSize(1)));
        }
        mvc.perform(get("/api/integrations/logs").with(SUPPORT)).andExpect(status().isOk());
        verify(logs).findTop100ByOrderByCreatedAtDesc();
    }

    @Test
    void aShopCanBeCorrectedButNotWithTheDomainOfAnotherShop() throws Exception {
        mvc.perform(edit(EDIT).with(OWNER)).andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Nouveau nom"))
                .andExpect(jsonPath("$.domain").value("nouveau.myshopify.com"));
        mvc.perform(edit(EDIT).with(SUPPORT)).andExpect(status().isForbidden());
        mvc.perform(edit("{\"name\":\"\",\"domain\":\"x\"}").with(OWNER)).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.title").value("Champs invalides"));

        when(shops.existsByDomainIgnoreCaseAndIdNot("nouveau.myshopify.com", ID)).thenReturn(true);
        mvc.perform(edit(EDIT).with(OWNER)).andExpect(status().isConflict());
    }

    @Test
    void onlyAShopWithoutOrdersCanBeDeleted() throws Exception {
        when(rawOrders.existsByShopId(ID)).thenReturn(true);
        mvc.perform(delete(SHOP).with(OWNER)).andExpect(status().isConflict()).andExpect(jsonPath("$.detail").isNotEmpty());
        verify(shops, never()).delete(any());

        when(rawOrders.existsByShopId(ID)).thenReturn(false);
        mvc.perform(delete(SHOP).with(SUPPORT)).andExpect(status().isForbidden()).andExpect(jsonPath("$.detail").isNotEmpty());
        mvc.perform(delete(SHOP).with(OWNER)).andExpect(status().isNoContent());
        verify(shops).delete(shop);
    }

    @Test
    void errorsAlwaysSayWhatIsWrong() throws Exception {
        mvc.perform(get(SHOP)).andExpect(status().isUnauthorized())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.detail").isNotEmpty()).andExpect(jsonPath("$.instance").value(SHOP));
        mvc.perform(get("/api/integrations/shops/abc").with(OWNER)).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").isNotEmpty());
    }
}
