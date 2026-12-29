package com.dropflow.logistics.entity;

import com.dropflow.logistics.enums.*;
import jakarta.persistence.*;

/** Société de livraison (ex. "Aramex Tunisie"). Un transporteur prend en charge plusieurs colis. */
@Entity
@Table(name = "carrier")
public class Carrier {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, unique = true, length = 100)
    private String name;

    @Enumerated(EnumType.STRING)
    @Column(name = "api_type", nullable = false, length = 20)
    private CarrierType apiType = CarrierType.MANUAL;

    protected Carrier() {
    }

    public Carrier(String name, CarrierType apiType) {
        this.name = name;
        this.apiType = apiType;
    }

    public void update(String name, CarrierType apiType) {
        this.name = name;
        this.apiType = apiType;
    }

    public Long getId() { return id; }
    public String getName() { return name; }
    public CarrierType getApiType() { return apiType; }
}
