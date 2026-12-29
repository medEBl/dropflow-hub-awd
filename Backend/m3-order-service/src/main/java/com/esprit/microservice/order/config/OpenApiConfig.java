package com.esprit.microservice.order.config;

import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.media.Content;
import io.swagger.v3.oas.models.media.IntegerSchema;
import io.swagger.v3.oas.models.media.MediaType;
import io.swagger.v3.oas.models.media.ObjectSchema;
import io.swagger.v3.oas.models.media.Schema;
import io.swagger.v3.oas.models.media.StringSchema;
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
                // adresse relative : "Execute" appelle la Gateway si la page est ouverte sur 8080, M3 si elle l'est sur 8083
                .addServersItem(new Server().url("/").description("Adresse de cette page (Gateway ou M3)"))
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

    // Toutes les operations peuvent repondre 401 ou 403, et toutes les erreurs ont le meme corps (Problem Details, RFC 9457) :
    // on l'ajoute ici une seule fois au lieu de le repeter sur chaque methode du controleur
    @Bean
    public OpenApiCustomizer errorResponses() {
        return api -> {
            api.getComponents().addSchemas("ProblemDetail", new ObjectSchema()
                    .addProperty("type", new StringSchema().example("about:blank"))
                    .addProperty("title", new StringSchema().example("Not Found"))
                    .addProperty("status", new IntegerSchema().example(404))
                    .addProperty("detail", new StringSchema().example("Commande introuvable : 99999"))
                    .addProperty("instance", new StringSchema().example("/api/orders/99999")));
            Content errorBody = new Content().addMediaType("application/problem+json",
                    new MediaType().schema(new Schema<>().$ref("#/components/schemas/ProblemDetail")));
            api.getPaths().values().forEach(path -> path.readOperations().forEach(operation -> {
                operation.getResponses()
                        .addApiResponse("401", new ApiResponse().description("Jeton absent, invalide ou expire"))
                        .addApiResponse("403", new ApiResponse().description("Role non autorise pour cette operation"));
                operation.getResponses().forEach((code, response) -> {
                    if (code.startsWith("4") || code.startsWith("5")) {
                        response.setContent(errorBody);
                    }
                });
            }));
        };
    }
}
