package com.dropflow.logistics.client;

import com.dropflow.logistics.exception.ResourceNotFoundException;
import com.dropflow.logistics.exception.ServiceUnavailableException;
import feign.FeignException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.cloud.openfeign.FallbackFactory;
import org.springframework.stereotype.Component;

/**
 * Appelée quand l'appel à M3 échoue : M3 arrêté, trop lent, erreur, ou circuit ouvert.
 * L'erreur technique devient une exception métier, que l'appelant traite ou que GlobalExceptionHandler traduit en HTTP.
 */
@Component
public class OrderClientFallbackFactory implements FallbackFactory<OrderClient> {

    private static final Logger log = LoggerFactory.getLogger(OrderClientFallbackFactory.class);

    @Override
    public OrderClient create(Throwable cause) {
        return id -> {
            if (cause instanceof FeignException.NotFound) {
                throw new ResourceNotFoundException("Order", id);   // M3 répond, mais ne connaît pas la commande
            }
            log.warn("commandes-service (M3) unavailable for order {}: {}", id, cause.toString());
            throw new ServiceUnavailableException("Order service (M3) is unavailable, try again later");
        };
    }
}
