# M4 — diagramme de séquence : d'une commande confirmée à la livraison

```mermaid
sequenceDiagram
    actor L as Agent logistique
    participant F as Front (Next.js)
    participant K as Keycloak
    participant G as API Gateway
    participant E as Eureka
    participant M4 as M4 logistique-service
    participant DB as PostgreSQL logistics_db
    participant R as RabbitMQ
    participant M3 as M3 commandes-service
    participant A as M5 / M7

    M3-)R: ORDER_CONFIRMED (orders.confirmed)
    R-)M4: file m4.orders.confirmed
    M4->>DB: colis + collecte TO_COLLECT
    M4-)R: ACK après le commit

    L->>F: connexion
    F->>K: login
    K-->>F: JWT (rôle LOGISTICS)

    L->>F: collecter, emballer
    F->>G: PUT /api/logistics/pickups/{id}/collect, POST /api/logistics/parcels/{id}/pack (Bearer)
    G->>E: où est logistique-service ?
    G->>M4: lb://logistique-service
    M4->>M4: vérifie le JWT (401) et le rôle (403)
    M4->>DB: PACKED + n° de suivi unique
    M4-->>F: 201

    L->>F: imprimer le bordereau
    F->>G: GET /api/logistics/parcels/{id}/label
    G->>M4: lb://logistique-service
    M4->>M3: OpenFeign GET /api/orders/{orderId} (nom Eureka, même JWT)
    alt M3 répond
        M3-->>M4: client (nom, téléphone, adresse)
        M4-->>F: bordereau avec l'adresse
    else M3 arrêté, trop lent, ou circuit ouvert
        M4-->>F: bordereau sans l'adresse (repli)
    end

    L->>F: expédier, livrer
    F->>G: PUT /api/logistics/parcels/{id}/ship, puis /deliver
    G->>M4: lb://logistique-service
    M4->>DB: DELIVERED + montant encaissé
    M4-)R: PARCEL_DELIVERED (shipment.delivered)
    R-)A: M5 répartit l'argent, M7 journalise
    R-)M3: la commande passe à CLOSED
```
