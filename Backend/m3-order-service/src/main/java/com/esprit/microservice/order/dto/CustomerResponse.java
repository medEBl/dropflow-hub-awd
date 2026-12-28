package com.esprit.microservice.order.dto;

public record CustomerResponse(Long id, String fullName, String phone, String address, String city) {
}
