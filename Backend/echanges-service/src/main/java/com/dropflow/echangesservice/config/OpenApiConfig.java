package com.dropflow.echangesservice.config;

import io.swagger.v3.core.converter.ModelConverters;
import io.swagger.v3.oas.models.Components;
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
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.ProblemDetail;

@Configuration
public class OpenApiConfig {

    @Bean
    public OpenAPI echangesOpenApi(
            @Value("${dropflow.security.token-url:http://localhost:8180/realms/dropflow/protocol/openid-connect/token}") String tokenUrl,
            @Value("${springdoc.swagger-ui.oauth.client-id:dropflow-swagger}") String swaggerClientId) {
        return new OpenAPI().info(new Info()
                .title("DropFlow Hub - M6 Exchange Requests API")
                .version("0.0.1")
                .description("""
                        Post-delivery after-sales: open an exchange request, record the return inspection,
                        then approve (replacement shipped) or reject it.
                        Lifecycle: PENDING_VERIFICATION -> INSPECTED -> APPROVED | REJECTED;
                        PENDING_VERIFICATION -> REJECTED | CANCELLED.
                        Errors use RFC 7807 Problem Details (application/problem+json).
                        Security (S8): click Authorize and log in with a Keycloak user of realm "dropflow"
                        (e.g. agent1 / agent1), or paste an access token."""))
                // relative address: "Execute" goes through the Gateway when the page is opened on 8080
                .addServersItem(new Server().url("/").description("Address of this page (Gateway or M6)"))
                .components(new Components()
                        .addSecuritySchemes("keycloak", new SecurityScheme()
                                .type(SecurityScheme.Type.OAUTH2)
                                .description("Keycloak login (password flow), client " + swaggerClientId)
                                .flows(new OAuthFlows().password(new OAuthFlow().tokenUrl(tokenUrl))))
                        .addSecuritySchemes("bearer", new SecurityScheme()
                                .type(SecurityScheme.Type.HTTP).scheme("bearer").bearerFormat("JWT")))
                // one OR the other is enough
                .addSecurityItem(new SecurityRequirement().addList("keycloak"))
                .addSecurityItem(new SecurityRequirement().addList("bearer"));
    }

    /** 401 and 403 are possible on every operation and every error has the same body: added once here. */
    @Bean
    public OpenApiCustomizer errorResponses() {
        return api -> {
            ModelConverters.getInstance().read(ProblemDetail.class).forEach(api.getComponents()::addSchemas);
            Content errorBody = new Content().addMediaType("application/problem+json",
                    new MediaType().schema(new Schema<>().$ref("#/components/schemas/ProblemDetail")));
            api.getPaths().values().forEach(path -> path.readOperations().forEach(operation -> {
                operation.getResponses()
                        .addApiResponse("401", new ApiResponse().description("Token missing, invalid or expired"))
                        .addApiResponse("403", new ApiResponse().description("Your role does not allow this action"));
                operation.getResponses().forEach((code, response) -> {
                    if (code.startsWith("4") || code.startsWith("5")) {
                        response.setContent(errorBody);
                    }
                });
            }));
        };
    }
}
