package com.dropflow.m2.client;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.security.oauth2.client.OAuth2AuthorizeRequest;
import org.springframework.security.oauth2.client.OAuth2AuthorizedClient;
import org.springframework.security.oauth2.client.OAuth2AuthorizedClientManager;

import feign.RequestInterceptor;

/**
 * Configuration propre au client M1 (volontairement sans @Configuration : elle ne s'applique qu'à ProductStockClient).
 * Ajoute « Authorization: Bearer &lt;jeton SERVICE&gt; », obtenu de Keycloak en client_credentials, mis en cache
 * et renouvelé par Spring Security. dropflow.m2.service-token.enabled=false (profil local, sans Keycloak) le retire.
 */
public class ProductStockClientConfig {

    @Bean
    RequestInterceptor serviceTokenInterceptor(OAuth2AuthorizedClientManager authorizedClientManager,
                                               @Value("${spring.application.name}") String applicationName,
                                               @Value("${dropflow.m2.service-token.enabled:true}") boolean enabled) {
        return template -> {
            if (!enabled) {
                return;
            }
            OAuth2AuthorizedClient client = authorizedClientManager.authorize(
                    OAuth2AuthorizeRequest.withClientRegistrationId("keycloak").principal(applicationName).build());
            if (client == null) {
                throw new IllegalStateException("Jeton SERVICE indisponible (client Keycloak « keycloak »)");
            }
            template.header("Authorization", "Bearer " + client.getAccessToken().getTokenValue());
        };
    }
}
