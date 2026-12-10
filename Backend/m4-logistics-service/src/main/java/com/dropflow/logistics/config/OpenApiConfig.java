package com.dropflow.logistics.config;

import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.servers.Server;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.util.List;

@Configuration
public class OpenApiConfig {

    @Bean
    public OpenAPI logisticsOpenApi(@Value("${server.port:8084}") String port) {
        return new OpenAPI()
                .info(new Info()
                        .title("DropFlow Hub - M4 Logistique & Fulfillment API")
                        .version("1.0.0")
                        .description("Collecte chez le fournisseur, contrôle + emballage, bordereau, "
                                + "remise au transporteur et livraison COD."))
                .servers(List.of(new Server().url("http://localhost:" + port).description("Local")));
    }
}
