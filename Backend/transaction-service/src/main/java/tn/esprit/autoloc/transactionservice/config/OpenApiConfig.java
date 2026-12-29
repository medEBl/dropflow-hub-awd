package tn.esprit.autoloc.transactionservice.config;

import io.swagger.v3.oas.annotations.OpenAPIDefinition;
import io.swagger.v3.oas.annotations.info.Info;
import io.swagger.v3.oas.annotations.enums.SecuritySchemeType;
import io.swagger.v3.oas.annotations.security.SecurityScheme;
import io.swagger.v3.oas.annotations.servers.Server;
import io.swagger.v3.oas.models.media.Content;
import io.swagger.v3.oas.models.media.MediaType;
import io.swagger.v3.oas.models.media.Schema;
import io.swagger.v3.oas.models.responses.ApiResponse;
import io.swagger.v3.oas.models.security.OAuthFlow;
import io.swagger.v3.oas.models.security.OAuthFlows;
import io.swagger.v3.oas.models.security.SecurityRequirement;
import org.springdoc.core.customizers.OpenApiCustomizer;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
@SecurityScheme(
        name = "keycloakBearer",
        type = SecuritySchemeType.HTTP,
        scheme = "bearer",
        bearerFormat = "JWT"
)
@OpenAPIDefinition(info = @Info(
        title = "DropFlow Transaction Service API",
        version = "1.0",
        description = "API financière de DropFlow Hub."
),
        // Adresse relative : « Execute » passe par la Gateway si la page est ouverte sur 8080, par M5 sur 8085
        servers = @Server(url = "/", description = "Adresse de cette page (Gateway ou M5)"))
public class OpenApiConfig {

    /** Connexion Keycloak, 401 et 403 sur toutes les routes qui demandent un jeton, et le même corps pour toutes les erreurs. */
    @Bean
    OpenApiCustomizer securityAndErrors(
            @Value("${dropflow.security.token-url:http://localhost:8180/realms/dropflow/protocol/openid-connect/token}") String tokenUrl) {
        return api -> {
            api.getComponents().addSecuritySchemes("keycloak", new io.swagger.v3.oas.models.security.SecurityScheme()
                    .type(io.swagger.v3.oas.models.security.SecurityScheme.Type.OAUTH2)
                    .description("Connexion Keycloak (password flow), client dropflow-swagger")
                    .flows(new OAuthFlows().password(new OAuthFlow().tokenUrl(tokenUrl))));
            Content errorBody = new Content().addMediaType("application/json",
                    new MediaType().schema(new Schema<>().$ref("#/components/schemas/ApiErrorResponse")));
            api.getPaths().values().forEach(path -> path.readOperations().forEach(operation -> {
                if (operation.getSecurity() != null && !operation.getSecurity().isEmpty()) {
                    // l'un OU l'autre suffit : connexion Keycloak ou jeton collé
                    operation.addSecurityItem(new SecurityRequirement().addList("keycloak"));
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
