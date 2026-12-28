package tn.esprit.autoloc.transactionservice.client;

import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;

/** M3. Without a url, Feign finds commandes-service in Eureka. */
@FeignClient(name = "commandes-service", url = "${dropflow.clients.commandes-service.url:}",
        configuration = ServiceTokenFeignConfig.class)
public interface OrdersClient {

    @GetMapping("/api/orders/{id}")
    OrderView findOrder(@PathVariable("id") Long id);
}
