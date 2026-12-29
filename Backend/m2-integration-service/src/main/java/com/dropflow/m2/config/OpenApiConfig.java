package com.dropflow.m2.config;

import org.springdoc.core.customizers.OpenApiCustomizer;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.ProblemDetail;

import io.swagger.v3.core.converter.ModelConverters;
import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.media.Content;
import io.swagger.v3.oas.models.media.MediaType;
import io.swagger.v3.oas.models.media.Schema;
import io.swagger.v3.oas.models.responses.ApiResponse;
import io.swagger.v3.oas.models.security.OAuthFlow;
import io.swagger.v3.oas.models.security.OAuthFlows;
import io.swagger.v3.oas.models.security.SecurityRequirement;
import io.swagger.v3.oas.models.security.SecurityScheme;
import io.swagger.v3.oas.models.servers.Server;

/** Swagger, avec le bouton « Authorize » : connexion Keycloak ou jeton collé à la main. */
@Configuration
public class OpenApiConfig {

    @Bean
    OpenAPI integrationOpenApi(
            @Value("${dropflow.security.token-url:http://localhost:8180/realms/dropflow/protocol/openid-connect/token}") String tokenUrl) {
        return new OpenAPI()
                .info(new Info()
                        .title("DropFlow Hub - M2 Intégration des boutiques")
                        .version("1.0.0")
                        .description("Connexion des boutiques Shopify et WooCommerce, réception de leurs commandes. "
                                + "Sécurité : cliquer sur Authorize et se connecter avec merchant1 / merchant1 ou admin1 / admin1, "
                                + "ou coller un jeton. Les webhooks n'ont pas de jeton : la boutique les signe (HMAC)."))
                // Adresse relative : « Execute » passe par la Gateway si la page est ouverte sur 8080, par M2 sur 8082
                .addServersItem(new Server().url("/").description("Adresse de cette page (Gateway ou M2)"))
                .components(new Components()
                        .addSecuritySchemes("keycloak", new SecurityScheme()
                                .type(SecurityScheme.Type.OAUTH2)
                                .description("Connexion Keycloak (password flow), client dropflow-swagger")
                                .flows(new OAuthFlows().password(new OAuthFlow().tokenUrl(tokenUrl))))
                        .addSecuritySchemes("bearer", new SecurityScheme()
                                .type(SecurityScheme.Type.HTTP).scheme("bearer").bearerFormat("JWT")));
    }

    /** Jeton, 401 et 403 sur toutes les routes sauf les webhooks, et le même corps pour toutes les erreurs. */
    @Bean
    OpenApiCustomizer securityAndErrors() {
        return api -> {
            ModelConverters.getInstance().read(ProblemDetail.class).forEach(api.getComponents()::addSchemas);
            Content errorBody = new Content().addMediaType("application/problem+json",
                    new MediaType().schema(new Schema<>().$ref("#/components/schemas/ProblemDetail")));
            api.getPaths().forEach((path, item) -> item.readOperations().forEach(operation -> {
                if (!path.startsWith("/api/webhooks")) {
                    operation.addSecurityItem(new SecurityRequirement().addList("keycloak"));
                    operation.addSecurityItem(new SecurityRequirement().addList("bearer"));
                    operation.getResponses()
                            .addApiResponse("401", new ApiResponse().description("Jeton absent, invalide ou expiré"))
                            .addApiResponse("403", new ApiResponse().description("Rôle non autorisé pour cette action"));
                }
                operation.getResponses().forEach((code, response) -> {
                    if (code.startsWith("4") || code.startsWith("5")) {
                        response.setContent(errorBody);
                    }
                });
            }));
        };
    }
}
