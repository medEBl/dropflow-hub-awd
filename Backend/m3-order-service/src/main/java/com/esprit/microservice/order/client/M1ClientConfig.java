package com.esprit.microservice.order.client;

import feign.RequestInterceptor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.http.HttpHeaders;
import org.springframework.security.oauth2.client.OAuth2AuthorizeRequest;
import org.springframework.security.oauth2.client.OAuth2AuthorizedClient;
import org.springframework.security.oauth2.client.OAuth2AuthorizedClientManager;

// Configuration du seul client M1 (volontairement SANS @Configuration : elle ne s'applique qu'a ProductClient).
// Ajoute "Authorization: Bearer <jeton SERVICE de M3>" a chaque appel vers M1.
// Pourquoi pas le token de l'agent ? M1 n'accepte /deduct qu'avec le role SERVICE ou ADMIN :
// un agent ne doit pas pouvoir retirer du stock directement chez M1, c'est M3 (le service) qui le fait.
public class M1ClientConfig {

    @Bean
    RequestInterceptor serviceTokenInterceptor(OAuth2AuthorizedClientManager authorizedClientManager,
                                               @Value("${spring.application.name}") String applicationName,
                                               @Value("${dropflow.security.enabled:true}") boolean securityEnabled) {
        return template -> {
            if (!securityEnabled) {
                return;   // demo sans Keycloak : aucun jeton
            }
            OAuth2AuthorizedClient client = authorizedClientManager.authorize(
                    OAuth2AuthorizeRequest.withClientRegistrationId("keycloak").principal(applicationName).build());
            if (client == null) {
                throw new IllegalStateException("Jeton SERVICE indisponible (client Keycloak m3-order-service)");
            }
            template.header(HttpHeaders.AUTHORIZATION, "Bearer " + client.getAccessToken().getTokenValue());
        };
    }
}
