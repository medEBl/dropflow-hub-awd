package com.dropflow.logistics.enums;

/** Mode d'intégration avec la société de livraison. */
public enum CarrierType {
    /** Le transporteur expose une API (suivi automatique, prévu plus tard). */
    API,
    /** Remise manuelle au livreur, statuts saisis par l'agent logistique. */
    MANUAL
}
