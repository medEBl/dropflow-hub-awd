package com.dropflow.support.config;

import io.swagger.v3.core.converter.ModelConverters;
import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.media.Content;
import io.swagger.v3.oas.models.media.MediaType;
import io.swagger.v3.oas.models.media.Schema;
import io.swagger.v3.oas.models.responses.ApiResponse;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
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

@Configuration
public class OpenApiConfig {

    @Bean
    public OpenAPI supportOpenApi(@Value("${dropflow.security.token-url}") String tokenUrl) {
        return new OpenAPI().info(new Info()
                .title("DropFlow Hub - M7 Support & Logs API")
                .version("0.0.1")
                .description("""
                        Two parts: advice tickets on ad campaigns (merchant asks, support agent answers) and the
                        audit log of every event sent by M1 to M6 through RabbitMQ (admin only).
                        Errors use RFC 7807 Problem Details (application/problem+json).
                        Security: click Authorize and log in with a Keycloak user of realm "dropflow"
                        (merchant1, support1 or admin1; password = username), or paste an access token."""))
                // relative address: "Execute" goes through the Gateway when the page is opened on 8080
                .addServersItem(new Server().url("/").description("Address of this page (Gateway or M7)"))
                .components(new Components()
                        .addSecuritySchemes("keycloak", new SecurityScheme()
                                .type(SecurityScheme.Type.OAUTH2)
                                .description("Keycloak login (password flow)")
                                .flows(new OAuthFlows().password(new OAuthFlow().tokenUrl(tokenUrl))))
                        .addSecuritySchemes("bearer", new SecurityScheme()
                                .type(SecurityScheme.Type.HTTP).scheme("bearer").bearerFormat("JWT")))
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
