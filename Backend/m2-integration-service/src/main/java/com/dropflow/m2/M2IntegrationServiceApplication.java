package com.dropflow.m2;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.cloud.client.discovery.EnableDiscoveryClient;

/**
 * M2 — Integration Service : reçoit les webhooks des boutiques (Shopify, WooCommerce),
 * conserve le payload brut (JSONB), normalise la commande, vérifie les SKU auprès de M1 (m1-product-service)
 * (OpenFeign) puis publie EXTERNAL_ORDER_IMPORTED sur RabbitMQ pour M3.
 * M2 est un adaptateur d'ingestion : il ne possède pas l'agrégat Commande (propriété de M3).
 */
@SpringBootApplication
@EnableDiscoveryClient
public class M2IntegrationServiceApplication {

    public static void main(String[] args) {
        SpringApplication.run(M2IntegrationServiceApplication.class, args);
    }
}
