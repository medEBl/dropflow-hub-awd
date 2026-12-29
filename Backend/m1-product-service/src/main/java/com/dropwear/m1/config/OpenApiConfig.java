package com.dropwear.m1.config;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.Operation;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.media.ArraySchema;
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
import io.swagger.v3.oas.models.tags.Tag;
import org.springdoc.core.customizers.OperationCustomizer;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.core.annotation.AnnotatedElementUtils;

/**
 * Documentation OpenAPI 3 de M1 (Swagger UI : {@code /swagger-ui.html}, spécification : {@code /v3/api-docs}).
 *
 * <p>Les rôles affichés pour chaque opération sont <b>lus depuis {@code @PreAuthorize}</b> : la documentation ne peut donc
 * pas diverger de ce qui est réellement appliqué par Spring Security.
 */
@Configuration
public class OpenApiConfig {

    public static final String BEARER_SCHEME = "bearerAuth";
    public static final String ROLES_EXTENSION = "x-required-roles";

    private static final String PROBLEM_SCHEMA = "Problem";
    private static final List<String> PROBLEM_STATUS_CODES = List.of("400", "403", "404", "409", "503");
    private static final Pattern ROLE = Pattern.compile("'([A-Z_]+)'");

    @Bean
    OpenAPI m1OpenApi(
            @Value("${dropflow.security.token-url:http://localhost:8180/realms/dropflow/protocol/openid-connect/token}") String tokenUrl) {
        return new OpenAPI()
                // Adresse relative : « Try it out » appelle l'origine de la page, en direct comme via la Gateway.
                .servers(List.of(new Server().url("/")))
                .info(new Info()
                        .title("DropFlow Hub — M1 Product & Stock Service")
                        .version("0.1.0")
                        .description("""
                                Catalogue B2B (produits, variantes, prix de gros) et **stock partagé** : stock physique, \
                                réservé et disponible, réservations par marchand avec expiration, déduction idempotente \
                                (M3), réapprovisionnement et alerte `STOCK_LOW_ALERT` publiée vers M7 via RabbitMQ.

                                **Authentification** : jeton JWT Keycloak (`Authorization: Bearer …`). Cliquez sur \
                                **Authorize**, puis connectez-vous avec Keycloak (ex. `supplier1` / `supplier1`) ou collez un jeton d'accès. Les rôles métier sont `SUPPLIER`, `MERCHANT`, \
                                `ADMIN` et `SERVICE` ; `supplierId` / `merchantId` sont toujours dérivés du jeton.

                                **Erreurs** : format RFC 7807 (`application/problem+json`) avec un champ `code` stable \
                                (`INSUFFICIENT_STOCK`, `PRODUCT_NOT_FOUND`, `FORBIDDEN`…). Un JSON illisible renvoie                                 `400 MALFORMED_REQUEST` ; une validation échouée `400 VALIDATION_ERROR` avec la liste `errors`."""))
                // l'un OU l'autre suffit
                .addSecurityItem(new SecurityRequirement().addList("keycloak"))
                .addSecurityItem(new SecurityRequirement().addList(BEARER_SCHEME))
                .components(new Components()
                        .addSecuritySchemes("keycloak", new SecurityScheme()
                                .type(SecurityScheme.Type.OAUTH2)
                                .description("Connexion Keycloak (password flow), client dropflow-swagger")
                                .flows(new OAuthFlows().password(new OAuthFlow().tokenUrl(tokenUrl))))
                        .addSecuritySchemes(BEARER_SCHEME, new SecurityScheme()
                                .type(SecurityScheme.Type.HTTP)
                                .scheme("bearer")
                                .bearerFormat("JWT")
                                .description("Jeton d'accès Keycloak (realm `dropflow`)."))
                        .addSchemas(PROBLEM_SCHEMA, problemSchema()))
                .addTagsItem(new Tag().name("Produits").description("Catalogue : publication, consultation, mise à jour."))
                .addTagsItem(new Tag().name("Stock et réservations")
                        .description("Réservation par marchand, déduction après commande, réapprovisionnement, journal des mouvements."));
    }

    /** Ajoute à chaque opération les rôles requis (depuis {@code @PreAuthorize}) et les réponses 401 / 403 communes. */
    @Bean
    OperationCustomizer securityDocumentation() {
        return (operation, handlerMethod) -> {
            PreAuthorize preAuthorize = AnnotatedElementUtils.findMergedAnnotation(handlerMethod.getMethod(), PreAuthorize.class);
            if (preAuthorize != null) {
                List<String> roles = rolesOf(preAuthorize.value());
                if (!roles.isEmpty()) {
                    String line = "**Rôles requis** : " + String.join(", ", roles.stream().map(r -> "`" + r + "`").toList());
                    operation.setDescription(operation.getDescription() == null || operation.getDescription().isBlank()
                            ? line : operation.getDescription() + "\n\n" + line);
                    operation.addExtension(ROLES_EXTENSION, roles);
                }
            }
            addIfAbsent(operation, "401", "Jeton absent, expiré ou invalide (corps vide, en-tête `WWW-Authenticate`).");
            addIfAbsent(operation, "403", "Rôle insuffisant, ou ressource appartenant à un autre fournisseur / marchand.");
            attachProblemBody(operation);
            return operation;
        };
    }

    /** Les erreurs métier sont rendues par {@code ApiExceptionHandler} en RFC 7807 : on le dit pour chaque code concerné. */
    private static void attachProblemBody(Operation operation) {
        if (operation.getResponses() == null) {
            return;
        }
        for (String code : PROBLEM_STATUS_CODES) {
            ApiResponse response = operation.getResponses().get(code);
            // springdoc recopie par défaut le corps de la réponse de succès sur chaque @ApiResponse : on le remplace toujours.
            if (response != null) {
                response.setContent(new Content().addMediaType("application/problem+json",
                        new MediaType().schema(new Schema<>().$ref("#/components/schemas/" + PROBLEM_SCHEMA))));
            }
        }
    }

    private static Schema<?> problemSchema() {
        return new ObjectSchema()
                .description("Erreur RFC 7807 renvoyée par M1 (`application/problem+json`).")
                .addProperty("type", new StringSchema().example("about:blank"))
                .addProperty("title", new StringSchema().example("Conflit métier"))
                .addProperty("status", new IntegerSchema().example(409))
                .addProperty("detail", new StringSchema().example("Stock insuffisant pour WATCH-BLK-PRO : demandé 20, disponible 8"))
                .addProperty("instance", new StringSchema().example("/api/products/prd_3f9c/reserve"))
                .addProperty("code", new StringSchema()
                        .description("Code d'erreur stable, utilisable par les clients (ex. `INSUFFICIENT_STOCK`, `PRODUCT_NOT_FOUND`, "
                                + "`RESERVATION_EXPIRED`, `SKU_ALREADY_EXISTS`, `FORBIDDEN`, `VALIDATION_ERROR`).")
                        .example("INSUFFICIENT_STOCK"))
                .addProperty("errors", new ArraySchema().items(new StringSchema())
                        .description("Présent pour `VALIDATION_ERROR` : une entrée « champ : message » par violation."))
                .addProperty("variantSku", new StringSchema().description("`INSUFFICIENT_STOCK` uniquement."))
                .addProperty("requestedQty", new IntegerSchema().description("`INSUFFICIENT_STOCK` uniquement."))
                .addProperty("availableStock", new IntegerSchema().description("`INSUFFICIENT_STOCK` uniquement."))
                .required(List.of("status", "code"));
    }

    static List<String> rolesOf(String expression) {
        Set<String> roles = new LinkedHashSet<>();
        Matcher matcher = ROLE.matcher(expression);
        while (matcher.find()) {
            roles.add(matcher.group(1));
        }
        return new ArrayList<>(roles);
    }

    private static void addIfAbsent(Operation operation, String code, String description) {
        if (operation.getResponses() != null && !operation.getResponses().containsKey(code)) {
            operation.getResponses().addApiResponse(code, new ApiResponse().description(description));
        }
    }
}
