package com.dropflow.logistics.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/** Réglages métier de M4, centralisés sur le Config Server (config/logistique-service.yml). */
@ConfigurationProperties("dropflow.logistics")
public record LogisticsProperties(@DefaultValue("30000") int maxPackageWeightGrams) {
}
