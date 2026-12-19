package com.dropwear.m1;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableScheduling;

/**
 * M1 — Product &amp; Stock Service (DropFlow Hub).
 * Catalogue B2B fournisseur, variantes (SKU), prix de gros, réservations de stock par marchand, stock partagé.
 * Base : MongoDB. Messagerie : RabbitMQ (échange topic « dropflow.events.topic »).
 */
@SpringBootApplication
@EnableScheduling
public class M1ProductServiceApplication {

    public static void main(String[] args) {
        SpringApplication.run(M1ProductServiceApplication.class, args);
    }
}
