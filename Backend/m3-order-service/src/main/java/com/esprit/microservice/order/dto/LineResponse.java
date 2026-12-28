package com.esprit.microservice.order.dto;

// Vue simplifiee d'un article, au format attendu par M6 (echanges-service) :
// GET /api/orders/{id} -> "lines": [ { "productId": "...", "quantity": 2 } ]
public record LineResponse(String productId, int quantity) {
}
