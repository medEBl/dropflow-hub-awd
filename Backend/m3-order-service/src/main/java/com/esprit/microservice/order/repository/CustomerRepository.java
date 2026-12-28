package com.esprit.microservice.order.repository;

import com.esprit.microservice.order.entity.Customer;
import org.springframework.data.jpa.repository.JpaRepository;

public interface CustomerRepository extends JpaRepository<Customer, Long> {
}
