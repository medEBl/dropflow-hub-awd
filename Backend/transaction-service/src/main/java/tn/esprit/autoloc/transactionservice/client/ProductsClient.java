package tn.esprit.autoloc.transactionservice.client;

import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;

/** M1. Without a url, Feign finds produits-service in Eureka. */
@FeignClient(name = "produits-service", url = "${dropflow.clients.produits-service.url:}",
        configuration = ServiceTokenFeignConfig.class)
public interface ProductsClient {

    @GetMapping("/api/products/{id}")
    ProductView findProduct(@PathVariable("id") String id);
}
