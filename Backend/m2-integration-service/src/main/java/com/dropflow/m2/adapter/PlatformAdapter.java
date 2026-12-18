package com.dropflow.m2.adapter;

import com.dropflow.m2.domain.NormalizedOrder;
import com.dropflow.m2.domain.Platform;
import com.fasterxml.jackson.databind.JsonNode;

/**
 * Pattern Adapter : chaque plateforme a son propre format de webhook et son propre en-tête de signature.
 * Le reste du service ne manipule que NormalizedOrder.
 */
public interface PlatformAdapter {

    Platform platform();

    /** En-tête HTTP qui porte la signature HMAC-SHA256 (Base64) du corps brut. */
    String signatureHeader();

    /** Identifiant de la commande chez la plateforme ; sert à l'idempotence. */
    String externalOrderId(JsonNode payload);

    NormalizedOrder normalize(JsonNode payload);
}
