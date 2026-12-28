package com.dropflow.echangesservice.client;

import com.dropflow.echangesservice.client.dto.OrderView;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;

/**
 * M3 commandes-service. Without a url the call goes through Eureka (lb://commandes-service);
 * the "mock" profile points it at the stub in {@code mock.MockCommandesController}.
 * A 404 (order does not exist) arrives as FeignException.NotFound, handled in OrderVerifier.
 */
@FeignClient(name = "commandes-service", url = "${dropflow.clients.commandes-service.url:}")
public interface CommandesClient {

    @GetMapping("/api/orders/{orderId}")
    OrderView findOrder(@PathVariable("orderId") String orderId);
}
