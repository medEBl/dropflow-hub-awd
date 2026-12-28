package com.dropflow.logistics;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.cloud.client.discovery.EnableDiscoveryClient;

/**
 * M4 — Logistique & Fulfillment (DropFlow Hub).
 * Collecte chez le fournisseur, vérification + emballage, bordereau, remise au transporteur, livraison COD.
 */
@SpringBootApplication
@EnableDiscoveryClient
public class LogisticsApplication {

    public static void main(String[] args) {
        SpringApplication.run(LogisticsApplication.class, args);
    }
}
