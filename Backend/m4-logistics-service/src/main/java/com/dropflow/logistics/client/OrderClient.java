package com.dropflow.logistics.client;

import com.dropflow.logistics.client.dto.OrderView;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;

/**
 * Appel synchrone vers M3. Pas d'adresse en dur : "commandes-service" est le nom Eureka de M3, et le load balancer
 * choisit une instance. La propriété url ne sert qu'aux tests (faux M3).
 */
@FeignClient(name = "commandes-service", url = "${dropflow.clients.commandes-service.url:}",
        fallbackFactory = OrderClientFallbackFactory.class)
public interface OrderClient {

    @GetMapping("/api/orders/{id}")
    OrderView findOrder(@PathVariable("id") Long id);
}
