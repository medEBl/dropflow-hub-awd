package com.dropflow.echangesservice.client;

import com.dropflow.echangesservice.client.dto.ProductView;
import com.dropflow.echangesservice.client.dto.SkuView;
import com.dropflow.echangesservice.client.dto.StockDeduction;
import com.dropflow.echangesservice.client.dto.StockRestock;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;

/**
 * M1 produits-service. Without a url the call goes through Eureka (lb://produits-service);
 * the "mock" profile points it at the stub in {@code mock.MockProduitsController}.
 * M6 only calls it on approval, done by an ADMIN: a role M1 accepts for reading, deducting and restocking.
 * M1's refusals (404, 409) arrive as FeignException, handled in StockChecker and StockMover.
 */
@FeignClient(name = "produits-service", url = "${dropflow.clients.produits-service.url:}")
public interface ProduitsClient {

    @GetMapping("/api/products/{productId}")
    ProductView findProduct(@PathVariable("productId") String productId);

    @GetMapping("/api/products/sku/{sku}")
    SkuView findSku(@PathVariable("sku") String sku);

    @PutMapping("/api/products/{productId}/deduct")
    void deduct(@PathVariable("productId") String productId, @RequestBody StockDeduction body);

    @PutMapping("/api/products/{productId}/restock")
    void restock(@PathVariable("productId") String productId, @RequestBody StockRestock body);
}
