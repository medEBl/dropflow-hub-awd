/**
 * Clients synchrones (OpenFeign) de M4.
 *
 * <p><b>Volontairement vide :</b> M4 fonctionne en mode 100 % événementiel avec M3, M5 et M6
 * (slide 35, « Découplage total ») : toutes les données nécessaires (orderId, merchantId, productId,
 * codAmount) arrivent dans les événements RabbitMQ et sont copiées dans logistics_db. Ainsi, aucune
 * indisponibilité d'un autre service ne bloque le travail en entrepôt.</p>
 *
 * <p>Si un appel synchrone devient nécessaire (ex. lire l'adresse d'un fournisseur sur M1), il sera
 * ajouté ici sous la forme :</p>
 * <pre>
 * &#64;FeignClient(name = "m1-product-service", fallback = ProductClientFallback.class)
 * public interface ProductClient {
 *     &#64;GetMapping("/api/products/{id}")
 *     ProductDto getProduct(&#64;PathVariable String id);
 * }
 * </pre>
 * <p>avec le starter spring-cloud-starter-openfeign, un timeout court et un fallback Resilience4j.</p>
 */
package com.dropflow.logistics.client;
