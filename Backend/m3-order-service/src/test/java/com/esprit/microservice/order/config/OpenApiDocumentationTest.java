package com.esprit.microservice.order.config;

import com.esprit.microservice.order.controller.OrderController;
import com.esprit.microservice.order.security.AuthErrorHandlers;
import com.esprit.microservice.order.security.CurrentUser;
import com.esprit.microservice.order.security.SecurityConfig;
import com.esprit.microservice.order.service.OrderService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springdoc.core.configuration.SpringDocConfiguration;
import org.springdoc.core.properties.SpringDocConfigProperties;
import org.springdoc.webmvc.core.configuration.SpringDocWebMvcConfiguration;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.ImportAutoConfiguration;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// La documentation doit rester sous /api/orders (seul chemin que la Gateway envoie vers M3), ouverte sans token,
// et dire les codes de retour, la securite et le format des erreurs.
@WebMvcTest(OrderController.class)
@ImportAutoConfiguration({SpringDocConfiguration.class, SpringDocConfigProperties.class, SpringDocWebMvcConfiguration.class})
@Import({SecurityConfig.class, AuthErrorHandlers.class, CurrentUser.class, OpenApiConfig.class})
class OpenApiDocumentationTest {

    private static final String DOC = "/api/orders/v3/api-docs";
    private static final String CONFIRM = "$.paths['/api/orders/{id}/confirm'].put.responses";

    @Autowired private MockMvc mvc;
    @MockitoBean private OrderService orderService;
    @MockitoBean private JwtDecoder jwtDecoder;

    @Test
    @DisplayName("La documentation est ouverte sous /api/orders, avec une adresse relative pour passer par la Gateway")
    void documentationIsReachableThroughTheGatewayPath() throws Exception {
        mvc.perform(get(DOC)).andExpect(status().isOk())
                .andExpect(jsonPath("$.servers[0].url").value("/"))
                .andExpect(jsonPath("$.components.securitySchemes.bearer.scheme").value("bearer"));
    }

    @Test
    @DisplayName("Les codes de retour et le corps des erreurs sont documentes")
    void responseCodesAreDocumented() throws Exception {
        mvc.perform(get(DOC)).andExpect(status().isOk())
                .andExpect(jsonPath("$.paths['/api/orders'].post.responses['201'].content").exists())
                .andExpect(jsonPath("$.paths['/api/orders/queue'].get.responses['204']").exists())
                .andExpect(jsonPath(CONFIRM + "['200']").exists())
                .andExpect(jsonPath(CONFIRM + "['401']").exists())
                .andExpect(jsonPath(CONFIRM + "['403']").exists())
                .andExpect(jsonPath(CONFIRM + "['503']").exists())
                .andExpect(jsonPath(CONFIRM + "['409'].content['application/problem+json'].schema['$ref']")
                        .value("#/components/schemas/ProblemDetail"))
                .andExpect(jsonPath("$.components.schemas.ProblemDetail.properties.detail").exists());
    }
}
