package com.dropflow.echangesservice.client;

import com.dropflow.echangesservice.client.dto.ProductView;
import com.dropflow.echangesservice.client.dto.SkuView;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;

/**
 * M1 produits-service. Without a url the call goes through Eureka (lb://produits-service);
 * the "mock" profile points it at the stub in {@code mock.MockProduitsController}.
 * M1 accepts the roles SUPPLIER, MERCHANT, ADMIN and SERVICE; M6 only calls it on approval, done by an ADMIN.
 * A 404 (unknown product or SKU) arrives as FeignException.NotFound, handled in StockChecker.
 */
@FeignClient(name = "produits-service", url = "${dropflow.clients.produits-service.url:}")
public interface ProduitsClient {

    @GetMapping("/api/products/{productId}")
    ProductView findProduct(@PathVariable("productId") String productId);

    @GetMapping("/api/products/sku/{sku}")
    SkuView findSku(@PathVariable("sku") String sku);
}
