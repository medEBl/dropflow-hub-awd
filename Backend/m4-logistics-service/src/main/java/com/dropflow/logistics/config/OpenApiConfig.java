package com.dropflow.logistics.config;

import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.security.OAuthFlow;
import io.swagger.v3.oas.models.security.OAuthFlows;
import io.swagger.v3.oas.models.security.SecurityRequirement;
import io.swagger.v3.oas.models.security.SecurityScheme;
import io.swagger.v3.oas.models.servers.Server;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.util.List;

/** Swagger, avec le bouton "Authorize" : connexion Keycloak ou token collé à la main. */
@Configuration
public class OpenApiConfig {

    @Bean
    public OpenAPI logisticsOpenApi(
            @Value("${server.port:8084}") String port,
            @Value("${dropflow.security.token-url:http://localhost:8180/realms/dropflow/protocol/openid-connect/token}") String tokenUrl) {
        return new OpenAPI()
                .info(new Info()
                        .title("DropFlow Hub - M4 Logistique & Fulfillment API")
                        .version("1.0.0")
                        .description("Collecte chez le fournisseur, contrôle + emballage, bordereau, "
                                + "remise au transporteur et livraison COD. Sécurité : cliquer sur Authorize et se "
                                + "connecter avec un utilisateur du realm dropflow (rôle LOGISTICS pour agir sur les colis), "
                                + "ou coller un access token."))
                .servers(List.of(new Server().url("http://localhost:" + port).description("Local")))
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
