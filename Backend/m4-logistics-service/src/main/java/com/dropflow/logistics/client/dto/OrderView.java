package com.dropflow.logistics.client.dto;

/** Ce que M4 lit dans la réponse de GET /api/orders/{id} (M3) ; les autres champs sont ignorés. */
public record OrderView(Long id, Customer customer) {

    public record Customer(String fullName, String phone, String address, String city) {
    }
}
