package com.esprit.microservice.order.config;

import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.security.OAuthFlow;
import io.swagger.v3.oas.models.security.OAuthFlows;
import io.swagger.v3.oas.models.security.SecurityRequirement;
import io.swagger.v3.oas.models.security.SecurityScheme;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

// Swagger : bouton "Authorize" pour se connecter a Keycloak (ex. agent1 / agent1) ou coller un token
@Configuration
public class OpenApiConfig {

    @Bean
    public OpenAPI m3OpenApi(@Value("${dropflow.security.token-url}") String tokenUrl) {
        return new OpenAPI()
                .info(new Info()
                        .title("DropFlow Hub - M3 Commandes & Call Center")
                        .version("1.0.0")
                        .description("Commandes, file d'appels et confirmation (M3). Securite : cliquer sur "
                                + "Authorize et se connecter avec un utilisateur Keycloak du realm dropflow "
                                + "(agent1 / agent1, logistic1 / logistic1, merchant1 / merchant1...), "
                                + "ou coller un access token."))
                .components(new Components()
                        .addSecuritySchemes("keycloak", new SecurityScheme()
                                .type(SecurityScheme.Type.OAUTH2)
                                .description("Connexion Keycloak (password flow), client dropflow-swagger")
                                .flows(new OAuthFlows().password(new OAuthFlow().tokenUrl(tokenUrl))))
                        .addSecuritySchemes("bearer", new SecurityScheme()
                                .type(SecurityScheme.Type.HTTP).scheme("bearer").bearerFormat("JWT")))
                // l'un OU l'autre suffit
                .addSecurityItem(new SecurityRequirement().addList("keycloak"))
                .addSecurityItem(new SecurityRequirement().addList("bearer"));
    }
}
