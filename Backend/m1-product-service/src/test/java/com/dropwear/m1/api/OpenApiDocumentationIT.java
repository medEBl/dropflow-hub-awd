package com.dropwear.m1.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MvcResult;

import com.dropwear.m1.support.AbstractIntegrationTest;

/**
 * La documentation Swagger / OpenAPI est un contrat : ces tests garantissent qu'elle reste complète, qu'elle ne divulgue
 * rien d'autre que le contrat, et qu'elle n'affaiblit pas la sécurité de l'API.
 */
class OpenApiDocumentationIT extends AbstractIntegrationTest {

    private static final Set<String> EXPECTED_OPERATIONS = new TreeSet<>(Set.of(
            "POST /api/products",
            "GET /api/products",
            "GET /api/products/sku/{sku}",
            "GET /api/products/{id}",
            "PUT /api/products/{id}",
            "PATCH /api/products/{id}/status",
            "POST /api/products/{id}/variants",
            "PUT /api/products/{id}/variants/{sku}",
            "DELETE /api/products/{id}",
            "POST /api/products/{id}/reserve",
            "GET /api/products/{id}/reservations/{reservationId}",
            "DELETE /api/products/{id}/reservations/{reservationId}",
            "PUT /api/products/{id}/deduct",
            "PUT /api/products/{id}/restock",
            "PUT /api/products/{id}/stock",
            "GET /api/products/{id}/movements"));

    private JsonNode doc;

    @BeforeEach
    void loadSpecificationWithoutAnyToken() throws Exception {
        doc = body(mvc.perform(get("/v3/api-docs")).andExpect(status().isOk()).andReturn());
    }

    @Test
    void specificationIsPublicValidOpenApi3AndListsEveryEndpointOfTheContract() {
        assertThat(doc.path("openapi").asText()).startsWith("3.");
        assertThat(doc.path("info").path("title").asText()).contains("M1");

        List<String> documented = new ArrayList<>();
        doc.path("paths").fields().forEachRemaining(path ->
                path.getValue().fieldNames().forEachRemaining(method -> documented.add(method.toUpperCase() + " " + path.getKey())));

        assertThat(documented).as("opérations documentées").containsExactlyInAnyOrderElementsOf(EXPECTED_OPERATIONS);
        assertThat(documented).as("l'actuator n'appartient pas au contrat").noneMatch(o -> o.contains("/actuator"));
    }

    @Test
    void theDocumentationPageBehindTheGatewayIsPublicAndUsesRelativeAddresses() throws Exception {
        mvc.perform(get("/docs.html")).andExpect(status().isOk());
        assertThat(doc.path("servers").path(0).path("url").asText()).isEqualTo("/");
    }

    @Test
    void bearerJwtIsTheDeclaredAuthenticationAndAppliesGlobally() {
        JsonNode scheme = doc.path("components").path("securitySchemes").path("bearerAuth");
        assertThat(scheme.path("type").asText()).isEqualTo("http");
        assertThat(scheme.path("scheme").asText()).isEqualTo("bearer");
        assertThat(scheme.path("bearerFormat").asText()).isEqualTo("JWT");
        assertThat(doc.path("security").toString()).contains("bearerAuth");
    }

    @Test
    void everyOperationIsDescribedWithItsRolesAndTheCommonErrors() {
        doc.path("paths").fields().forEachRemaining(path -> path.getValue().fields().forEachRemaining(entry -> {
            String name = entry.getKey().toUpperCase() + " " + path.getKey();
            JsonNode operation = entry.getValue();
            assertThat(operation.path("summary").asText()).as("%s : résumé", name).isNotBlank();
            assertThat(operation.path("tags")).as("%s : tag", name).isNotEmpty();
            assertThat(operation.path("x-required-roles")).as("%s : rôles requis", name).isNotEmpty();
            assertThat(operation.path("description").asText()).as("%s : rôles dans la description", name).contains("Rôles requis");
            assertThat(operation.path("responses").has("401")).as("%s : 401", name).isTrue();
            assertThat(operation.path("responses").has("403")).as("%s : 403", name).isTrue();
        }));
    }

    @Test
    void documentedRolesAreReadFromTheRulesActuallyEnforced() {
        assertThat(roles("PUT", "/api/products/{id}/deduct")).containsExactly("ADMIN", "SERVICE");
        assertThat(roles("POST", "/api/products/{id}/reserve")).containsExactly("MERCHANT", "ADMIN", "SERVICE");
        assertThat(roles("POST", "/api/products")).containsExactly("SUPPLIER", "ADMIN");
        assertThat(roles("GET", "/api/products/{id}")).containsExactly("SUPPLIER", "MERCHANT", "ADMIN", "SERVICE");
    }

    @Test
    void reserveContractMatchesThePresentation() {
        JsonNode reserve = operation("POST", "/api/products/{id}/reserve");
        JsonNode responses = reserve.path("responses");
        assertThat(responses.has("201")).isTrue();
        assertThat(responses.has("409")).isTrue();
        assertThat(responses.path("409").path("content").has("application/problem+json")).as("erreur RFC 7807").isTrue();

        List<String> headers = new ArrayList<>();
        reserve.path("parameters").forEach(p -> headers.add(p.path("in").asText() + ":" + p.path("name").asText()));
        assertThat(headers).contains("header:Idempotency-Key", "path:id");

        JsonNode request = doc.path("components").path("schemas").path("ReserveRequest");
        List<String> required = new ArrayList<>();
        request.path("required").forEach(n -> required.add(n.asText()));
        assertThat(required).containsExactlyInAnyOrder("variantSku", "reservedQty");
        assertThat(request.path("properties").fieldNames()).toIterable()
                .contains("merchantId", "variantSku", "reservedQty", "durationHours");
        assertThat(request.path("properties").path("reservedQty").path("minimum").asInt()).isEqualTo(1);
    }

    @Test
    void errorSchemaDescribesTheStableCodeAndTheValidationErrors() {
        JsonNode problem = doc.path("components").path("schemas").path("Problem");
        assertThat(problem.path("properties").fieldNames()).toIterable()
                .contains("status", "title", "detail", "code", "errors", "requestedQty", "availableStock");
        assertThat(operation("PUT", "/api/products/{id}/deduct").path("responses").path("409").path("content").toString())
                .contains("#/components/schemas/Problem");
    }

    @Test
    void createProductRequestPublishesItsConstraintsAndExamples() {
        JsonNode create = doc.path("components").path("schemas").path("CreateProductRequest");
        List<String> required = new ArrayList<>();
        create.path("required").forEach(n -> required.add(n.asText()));
        assertThat(required).contains("name", "variants");
        JsonNode variant = doc.path("components").path("schemas").path("VariantRequest");
        assertThat(variant.path("properties").path("sku").path("example").asText()).isNotBlank();
        assertThat(variant.path("properties").path("wholesalePrice").path("example").isMissingNode()).isFalse();
    }

    @Test
    void swaggerUiPageLoadsWithoutTokenButTheApiStaysProtected() throws Exception {
        mvc.perform(get("/swagger-ui/index.html")).andExpect(status().isOk());
        mvc.perform(get("/swagger-ui.html")).andExpect(status().is3xxRedirection());

        mvc.perform(get("/api/products")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/products/sku/ANY-SKU")).andExpect(status().isUnauthorized());
        mvc.perform(get("/actuator/env")).andExpect(status().isUnauthorized());
    }

    /** Un exemple affiché dans Swagger UI doit pouvoir être exécuté tel quel : on les rejoue contre l'API réelle. */
    @Test
    void documentedExamplesAreExecutableAgainstTheRealApi() throws Exception {
        MvcResult created = mvc.perform(post("/api/products").with(supplier("sup_doc")).contentType(MediaType.APPLICATION_JSON)
                        .content(example("POST", "/api/products", "Hoodie avec une variante")))
                .andExpect(status().isCreated()).andReturn();
        String id = body(created).get("id").asText();

        mvc.perform(post("/api/products/{id}/reserve", id).with(merchant("mer_doc")).contentType(MediaType.APPLICATION_JSON)
                        .content(example("POST", "/api/products/{id}/reserve", "Réservation 24 h")))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("ACTIVE"))
                .andExpect(jsonPath("$.reservationId").isNotEmpty());

        mvc.perform(put("/api/products/{id}/deduct", id).with(service()).contentType(MediaType.APPLICATION_JSON)
                        .content(example("PUT", "/api/products/{id}/deduct", "Depuis le stock partagé")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.duplicate").value(false))
                .andExpect(jsonPath("$.source").value("SHARED_STOCK"));
    }

    /** Corps valides pour chaque opération : la validation du corps précède l'autorisation, il faut donc un corps correct. */
    private static final Map<String, String> VALID_BODIES = Map.of(
            "POST /api/products", "{\"name\":\"X\",\"variants\":[{\"sku\":\"SW-1\",\"wholesalePrice\":1}]}",
            "PUT /api/products/{id}", "{\"brand\":\"x\"}",
            "PATCH /api/products/{id}/status", "{\"status\":\"ACTIVE\"}",
            "POST /api/products/{id}/variants", "{\"sku\":\"SW-2\",\"wholesalePrice\":1}",
            "PUT /api/products/{id}/variants/{sku}", "{\"wholesalePrice\":1}",
            "POST /api/products/{id}/reserve", "{\"variantSku\":\"SW-1\",\"reservedQty\":1}",
            "PUT /api/products/{id}/deduct", "{\"orderId\":\"O-1\",\"variantSku\":\"SW-1\",\"quantity\":1}",
            "PUT /api/products/{id}/restock", "{\"variantSku\":\"SW-1\",\"quantity\":1}",
            "PUT /api/products/{id}/stock", "{\"variantSku\":\"SW-1\",\"physicalStock\":1}");

    @Test
    void everyDocumentedOperationRejectsMissingTokensAndTokensWithoutAnM1Role() throws Exception {
        List<String[]> operations = new ArrayList<>();
        doc.path("paths").fields().forEachRemaining(path ->
                path.getValue().fieldNames().forEachRemaining(method -> operations.add(new String[] {method.toUpperCase(), path.getKey()})));
        assertThat(operations).hasSize(EXPECTED_OPERATIONS.size());

        for (String[] op : operations) {
            String url = op[1].replace("{id}", "prd_x").replace("{sku}", "SW-1").replace("{reservationId}", "res_x");
            String body = VALID_BODIES.get(op[0] + " " + op[1]);
            var anonymous = request(HttpMethod.valueOf(op[0]), url);
            var roleless = request(HttpMethod.valueOf(op[0]), url).with(as("nobody"));
            if (body != null) {
                anonymous.contentType(MediaType.APPLICATION_JSON).content(body);
                roleless.contentType(MediaType.APPLICATION_JSON).content(body);
            }
            mvc.perform(anonymous).andExpect(status().isUnauthorized());
            mvc.perform(roleless).andExpect(status().isForbidden());
        }
    }

    /** Chaque erreur 4xx réellement renvoyée doit être déclarée dans le contrat (régression constatée en exécutant tout Swagger). */
    @Test
    void clientErrorsActuallyReturnedAreDeclaredInTheContract() throws Exception {
        String id = createProduct("sup_doc2", "DOC-SKU-1", 10, 2);
        String twice = "{\"name\":\"X\",\"variants\":[{\"sku\":\"DUP-1\",\"wholesalePrice\":1},{\"sku\":\"DUP-1\",\"wholesalePrice\":1}]}";

        assertDeclared("POST", "/api/products", 400, "DUPLICATE_SKU_IN_REQUEST",
                mvc.perform(post("/api/products").with(supplier("sup_doc2")).contentType(MediaType.APPLICATION_JSON).content(twice)).andReturn());
        assertDeclared("PATCH", "/api/products/{id}/status", 400, null,
                mvc.perform(request(HttpMethod.PATCH, "/api/products/{id}/status", id).with(supplier("sup_doc2"))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"status\":\"NOPE\"}")).andReturn());
        assertDeclared("PUT", "/api/products/{id}/stock", 400, "VALIDATION_ERROR",
                mvc.perform(put("/api/products/{id}/stock", id).with(supplier("sup_doc2")).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"variantSku\":\"DOC-SKU-1\",\"physicalStock\":-1}")).andReturn());
        assertDeclared("GET", "/api/products/{id}/movements", 400, "INVALID_PAGINATION",
                mvc.perform(get("/api/products/{id}/movements?size=0", id).with(supplier("sup_doc2"))).andReturn());
        assertDeclared("PUT", "/api/products/{id}/deduct", 409, "INSUFFICIENT_STOCK",
                mvc.perform(put("/api/products/{id}/deduct", id).with(service()).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"orderId\":\"O-9\",\"variantSku\":\"DOC-SKU-1\",\"quantity\":999}")).andReturn());
    }

    private void assertDeclared(String method, String template, int status, String code, MvcResult result) throws Exception {
        assertThat(result.getResponse().getStatus()).as("%s %s", method, template).isEqualTo(status);
        assertThat(operation(method, template).path("responses").has(String.valueOf(status)))
                .as("%s %s : le code %d est renvoyé mais pas documenté", method, template, status).isTrue();
        if (code != null) {
            assertThat(body(result).path("code").asText()).isEqualTo(code);
            assertThat(operation(method, template).path("responses").path(String.valueOf(status)).path("description").asText())
                    .as("%s %s : le code %s doit être cité dans la documentation", method, template, code).contains(code);
        }
    }

    private String example(String method, String path, String name) {
        JsonNode value = operation(method, path).path("requestBody").path("content").path("application/json")
                .path("examples").path(name).path("value");
        assertThat(value.isMissingNode()).as("exemple « %s » de %s %s", name, method, path).isFalse();
        return value.isTextual() ? value.asText() : value.toString();
    }

    private JsonNode operation(String method, String path) {
        JsonNode op = doc.path("paths").path(path).path(method.toLowerCase());
        assertThat(op.isMissingNode()).as("%s %s documentée", method, path).isFalse();
        return op;
    }

    private List<String> roles(String method, String path) {
        List<String> roles = new ArrayList<>();
        operation(method, path).path("x-required-roles").forEach(n -> roles.add(n.asText()));
        return roles;
    }
}
