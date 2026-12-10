import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

/**
 * SIMULATEUR DU CONTRAT M1 — pour la démonstration de M2 SANS Docker uniquement.
 *
 * Le vrai M1 (Backend/m1-product-service) exige MongoDB et Keycloak, donc Docker. Ce programme imite seulement
 * l'opération que M2 consomme, telle que documentée dans le README (§8.4) : GET /api/products/sku/{sku}
 * → 200 SkuLookupResponse ou 404 SKU_NOT_FOUND. Il s'enregistre dans Eureka sous le nom m1-product-service :
 * M2 l'appelle donc exactement comme il appellera le vrai M1 (OpenFeign + nom Eureka). Pas de sécurité, pas de stock réel.
 *
 *   java M1ContractSimulator.java          (port 8081, Eureka sur localhost:8761)
 */
public class M1ContractSimulator {

    private static final int PORT = Integer.getInteger("port", 8081);
    private static final String EUREKA = System.getProperty("eureka", "http://localhost:8761/eureka");
    private static final String APP = "M1-PRODUCT-SERVICE";
    private static final String INSTANCE = "localhost:m1-product-service:" + PORT;

    /** sku → { productId, productName, productStatus, availableStock } : mêmes SKU que les commandes de démonstration. */
    private static final Map<String, String[]> CATALOG = Map.of(
            "DW-TSHIRT-NOIR-M", new String[]{"prd_demo_tshirt", "T-shirt DropFlow noir", "ACTIVE", "25"},
            "DW-HOODIE-GRIS-L", new String[]{"prd_demo_hoodie", "Hoodie DropFlow gris", "ACTIVE", "10"},
            "DW-CASQUETTE-NOIR", new String[]{"prd_demo_cap", "Casquette DropFlow noire", "ACTIVE", "0"});

    private static final HttpClient http = HttpClient.newHttpClient();

    public static void main(String[] args) throws Exception {
        HttpServer server = HttpServer.create(new InetSocketAddress(PORT), 0);
        server.createContext("/api/products/sku/", M1ContractSimulator::skuLookup);
        server.createContext("/actuator/health", exchange -> reply(exchange, 200, "{\"status\":\"UP\"}"));
        server.start();

        register();
        var heartbeat = Executors.newSingleThreadScheduledExecutor();
        heartbeat.scheduleAtFixedRate(M1ContractSimulator::renew, 30, 30, TimeUnit.SECONDS);
        Runtime.getRuntime().addShutdownHook(new Thread(() -> {
            heartbeat.shutdownNow();
            eureka("DELETE", "/apps/" + APP + "/" + INSTANCE, null);
            server.stop(0);
            System.out.println("Simulateur M1 arrêté et retiré d'Eureka");
        }));
        System.out.println("Simulateur du contrat M1 sur http://localhost:" + PORT + " (enregistré dans Eureka : m1-product-service)");
    }

    private static void skuLookup(HttpExchange exchange) throws IOException {
        String sku = exchange.getRequestURI().getPath().substring("/api/products/sku/".length()).toUpperCase(Locale.ROOT);
        String[] product = CATALOG.get(sku);
        System.out.println("GET /api/products/sku/" + sku + " → " + (product == null ? 404 : 200));
        if (product == null) {
            reply(exchange, 404, "{\"title\":\"Not Found\",\"status\":404,\"detail\":\"SKU inconnu : " + sku
                    + "\",\"code\":\"SKU_NOT_FOUND\"}");
            return;
        }
        reply(exchange, 200, """
                {"productId":"%s","sku":"%s","productName":"%s","supplierId":"sup_demo","productStatus":"%s",
                 "variantActive":true,"wholesalePrice":20.000,"currency":"TND","availableStock":%s}"""
                .formatted(product[0], sku, product[1], product[2], product[3]));
    }

    private static void register() {
        String body = """
                {"instance":{"instanceId":"%s","hostName":"localhost","app":"%s","ipAddr":"127.0.0.1","status":"UP",
                 "port":{"$":%d,"@enabled":"true"},"securePort":{"$":443,"@enabled":"false"},
                 "vipAddress":"m1-product-service","secureVipAddress":"m1-product-service",
                 "homePageUrl":"http://localhost:%d/","statusPageUrl":"http://localhost:%d/actuator/health",
                 "healthCheckUrl":"http://localhost:%d/actuator/health",
                 "dataCenterInfo":{"@class":"com.netflix.appinfo.InstanceInfo$DefaultDataCenterInfo","name":"MyOwn"}}}"""
                .formatted(INSTANCE, APP, PORT, PORT, PORT, PORT);
        int status = eureka("POST", "/apps/" + APP, body);
        System.out.println("Enregistrement Eureka : HTTP " + status);
    }

    private static void renew() {
        if (eureka("PUT", "/apps/" + APP + "/" + INSTANCE, null) == 404) {
            register();   // Eureka a redémarré : on se réenregistre
        }
    }

    private static int eureka(String method, String path, String json) {
        try {
            HttpRequest.Builder request = HttpRequest.newBuilder(URI.create(EUREKA + path)).header("Accept", "application/json");
            request = json == null ? request.method(method, HttpRequest.BodyPublishers.noBody())
                    : request.header("Content-Type", "application/json").method(method, HttpRequest.BodyPublishers.ofString(json));
            return http.send(request.build(), HttpResponse.BodyHandlers.discarding()).statusCode();
        } catch (IOException | InterruptedException e) {
            System.out.println("Eureka injoignable : " + e.getMessage());
            return -1;
        }
    }

    private static void reply(HttpExchange exchange, int status, String json) throws IOException {
        byte[] body = json.getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().add("Content-Type", status >= 400 ? "application/problem+json" : "application/json");
        exchange.sendResponseHeaders(status, body.length);
        try (OutputStream out = exchange.getResponseBody()) {
            out.write(body);
        }
    }
}
