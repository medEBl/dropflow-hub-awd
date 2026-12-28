package com.dropflow.echangesservice.repository;

import com.dropflow.echangesservice.entity.ExchangeRequest;
import com.dropflow.echangesservice.entity.enums.ExchangeStatus;
import org.springframework.data.jpa.domain.Specification;

import java.util.ArrayList;
import java.util.List;

/** Optional filters for GET /api/exchanges?status=&orderId=&merchantId= (null = no filter). */
public final class ExchangeRequestSpecifications {

    private ExchangeRequestSpecifications() {
    }

    public static Specification<ExchangeRequest> withFilters(ExchangeStatus status, String orderId, String merchantId) {
        List<Specification<ExchangeRequest>> specs = new ArrayList<>();
        if (status != null) {
            specs.add(hasStatus(status));
        }
        if (orderId != null && !orderId.isBlank()) {
            specs.add(hasOrderId(orderId));
        }
        if (merchantId != null && !merchantId.isBlank()) {
            specs.add(hasMerchantId(merchantId));
        }
        return specs.isEmpty() ? Specification.unrestricted() : Specification.allOf(specs);
    }

    public static Specification<ExchangeRequest> hasStatus(ExchangeStatus status) {
        return (root, query, cb) -> cb.equal(root.get("status"), status);
    }

    public static Specification<ExchangeRequest> hasOrderId(String orderId) {
        return (root, query, cb) -> cb.equal(root.get("orderId"), orderId);
    }

    public static Specification<ExchangeRequest> hasMerchantId(String merchantId) {
        return (root, query, cb) -> cb.equal(root.get("merchantId"), merchantId);
    }
}
