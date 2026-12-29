package com.dropwear.m1.config;

import org.apache.catalina.connector.Connector;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.web.embedded.tomcat.TomcatServletWebServerFactory;
import org.springframework.boot.web.server.WebServerFactoryCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Port supplémentaire réservé à Prometheus, actif seulement si {@code M1_METRICS_PORT} est défini. Ce port n'est pas
 * publié hors du réseau Docker ; sur le port public, {@code /actuator/prometheus} exige toujours un jeton.
 */
@Configuration
@ConditionalOnProperty("m1.metrics.port")
public class MetricsPortConfig {

    @Bean
    WebServerFactoryCustomizer<TomcatServletWebServerFactory> metricsConnector(
            @org.springframework.beans.factory.annotation.Value("${m1.metrics.port}") int port) {
        return factory -> {
            Connector connector = new Connector(TomcatServletWebServerFactory.DEFAULT_PROTOCOL);
            connector.setPort(port);
            factory.addAdditionalTomcatConnectors(connector);
        };
    }
}
