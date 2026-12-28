package com.dropflow.logistics.entity;

import jakarta.persistence.*;

/**
 * Entité "Package" du diagramme de classes : caractéristiques physiques du colis emballé.
 * Nommée comme dans l'UML. Attention : "Package" existe aussi dans java.lang, donc les classes qui
 * l'utilisent avec un import générique (entity.*) doivent l'importer explicitement.
 */
@Entity
@Table(name = "package")
public class Package {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** Poids en grammes (le contrat JSON de la slide 36 utilise packageWeightGrams). */
    @Column(name = "weight_grams", nullable = false)
    private Integer weightGrams;

    @Column(length = 50)
    private String dimensions;

    /** URL du bordereau d'expédition. */
    @Column(name = "label_url", nullable = false, length = 255)
    private String labelUrl;

    protected Package() {
    }

    public Package(Integer weightGrams, String dimensions, String labelUrl) {
        this.weightGrams = weightGrams;
        this.dimensions = dimensions;
        this.labelUrl = labelUrl;
    }

    public Long getId() { return id; }
    public Integer getWeightGrams() { return weightGrams; }
    public String getDimensions() { return dimensions; }
    public String getLabelUrl() { return labelUrl; }
}
