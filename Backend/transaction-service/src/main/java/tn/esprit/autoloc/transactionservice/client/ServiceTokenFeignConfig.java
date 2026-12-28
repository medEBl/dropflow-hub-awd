package tn.esprit.autoloc.transactionservice.client;

import feign.RequestInterceptor;
import org.springframework.context.annotation.Bean;
import org.springframework.http.HttpHeaders;
import org.springframework.security.oauth2.client.OAuth2AuthorizeRequest;
import org.springframework.security.oauth2.client.OAuth2AuthorizedClientManager;

/**
 * Adds M5's own SERVICE token (client_credentials) to the calls to M1 and M3: a RabbitMQ message carries no user token.
 * Not annotated with @Configuration on purpose, so it only applies to the clients that name it.
 */
public class ServiceTokenFeignConfig {

    @Bean
    RequestInterceptor serviceTokenInterceptor(OAuth2AuthorizedClientManager manager) {
        return template -> {
            var client = manager.authorize(OAuth2AuthorizeRequest.withClientRegistrationId("keycloak")
                    .principal("transactions-service").build());
            if (client == null) {
                throw new IllegalStateException("No SERVICE token available for m5-transaction-service");
            }
            template.header(HttpHeaders.AUTHORIZATION, "Bearer " + client.getAccessToken().getTokenValue());
        };
    }
}
