package com.dropflow.logistics.config;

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
import org.springdoc.core.customizers.OpenApiCustomizer;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.ProblemDetail;

import java.util.List;

/** Swagger, avec le bouton "Authorize" : connexion Keycloak ou token collé à la main. */
@Configuration
public class OpenApiConfig {

    @Bean
    public OpenAPI logisticsOpenApi(
            @Value("${dropflow.security.token-url:http://localhost:8180/realms/dropflow/protocol/openid-connect/token}") String tokenUrl) {
        return new OpenAPI()
                .info(new Info()
                        .title("DropFlow Hub - M4 Logistique & Fulfillment API")
                        .version("1.0.0")
                        .description("Collecte chez le fournisseur, contrôle + emballage, bordereau, "
                                + "remise au transporteur et livraison COD. Sécurité : cliquer sur Authorize et se "
                                + "connecter avec un utilisateur du realm dropflow (rôle LOGISTICS pour agir sur les colis), "
                                + "ou coller un access token."))
                // adresse relative : "Execute" passe par la Gateway si la page est ouverte sur 8080, par M4 sur 8084
                .servers(List.of(new Server().url("/").description("Adresse de cette page (Gateway ou M4)")))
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

    /** 401 et 403 possibles partout, et même corps (Problem Details) pour toutes les erreurs : ajoutés ici une seule fois. */
    @Bean
    public OpenApiCustomizer errorResponses() {
        return api -> {
            ModelConverters.getInstance().read(ProblemDetail.class).forEach(api.getComponents()::addSchemas);
            Content errorBody = new Content().addMediaType("application/problem+json",
                    new MediaType().schema(new Schema<>().$ref("#/components/schemas/ProblemDetail")));
            api.getPaths().values().forEach(path -> path.readOperations().forEach(operation -> {
                operation.getResponses()
                        .addApiResponse("401", new ApiResponse().description("Token absent, invalide ou expiré"))
                        .addApiResponse("403", new ApiResponse().description("Rôle non autorisé pour cette action"));
                operation.getResponses().forEach((code, response) -> {
                    if (code.startsWith("4") || code.startsWith("5")) {
                        response.setContent(errorBody);
                    }
                });
            }));
        };
    }
}
