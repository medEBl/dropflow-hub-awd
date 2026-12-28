# M4 — Intégration avec l'infrastructure DropFlow Hub (Eureka, API Gateway, Config Server, RabbitMQ)

Responsable : Eya Frikha — **Service de logistique et d'exécution (M4)** : collecte, emballage, bordereaux, expédition.

```
 Client / Front  --->  API Gateway (8080)  --lb://logistique-service-->  M4 (8084)
                              |                                            ^
                        Eureka (8761) <---- inscription ----  M4, Gateway  | ORDER_CONFIRMED (routing key orders.confirmed)
                        Config Server (8888) : configuration commune       |
 M3 Commandes (8083) --- publie sur l'exchange dropflow.events.topic ---> file m4.orders.confirmed
                                     RabbitMQ (5672, UI 15672)
```

## Compatibilité avec le dépôt (branche `develop`)

| Élément | Dépôt | M4 |
|---|---|---|
| Nom Eureka | Gateway : `uri: lb://logistique-service` | `spring.application.name=logistique-service` |
| Route Gateway | `Path=/api/logistics/**` | `/api/logistics/parcels/**`, `/api/logistics/pickups/**` |
| Port | README : M4 Logistics = 8084 | `server.port=8084` |
| Eureka | `http://localhost:8761/eureka` | `EUREKA_URL` (même valeur par défaut) |
| Config Server | 8888, profil native | `spring.config.import=optional:configserver:http://localhost:8888` |
| RabbitMQ | 5672 / 15672 | `RABBITMQ_PORT` (5672 par défaut) |
| Keycloak | realm `dropflow`, 8180 | `KEYCLOAK_ISSUER`, `KEYCLOAK_JWKS` (mêmes variables que M1, M2, M3 et M6) |
| Stack | Java 17 · Spring Boot 3.5.x · Spring Cloud 2025.0.x | Java 17 · Boot 3.5.6 · Cloud 2025.0.0 |

Aucune modification de la Gateway, d'Eureka ou du Config Server n'est nécessaire : la route M4 existe déjà.

## Lancer en local

Ordre : RabbitMQ et Keycloak → `eureka-server` → `config-server` → `api-gateway` → M4.

M4 avec PostgreSQL (profil par défaut, inscrit dans Eureka) :
```
cd Backend\m4-logistics-service
mvnw.cmd spring-boot:run
```

M4 sans PostgreSQL (profil `demo`, base H2 ; Eureka désactivé par défaut dans ce profil) :
```
mvnw.cmd spring-boot:run -Dspring-boot.run.profiles=demo -Dspring-boot.run.arguments=--eureka.client.enabled=true
```

Vérifications :
- http://localhost:8761 → `LOGISTIQUE-SERVICE` en **UP** (port 8084)
- http://localhost:8080/api/logistics/parcels → 401 sans token, 200 avec le token de `logistic1` (réponse de M4
  **via la Gateway** ; rôles : README §7)
- juste après le démarrage, la Gateway peut répondre 503 (`No servers available for service: logistique-service`)
  pendant ~30 s, le temps de rafraîchir sa liste Eureka.

## RabbitMQ (connexion avec M3)

- M4 écoute `m4.orders.confirmed` (clé `orders.confirmed`, publiée par M3) et `m4.exchange.approved`
  (clé `exchange.approved`, M6) sur l'exchange topic `dropflow.events.topic`.
- M4 publie `shipment.delivered` (PARCEL_DELIVERED, pour M5), `shipment.status.updated` et `shipment.failed`.
- Convention de l'équipe (`Documentation/contracts/m3.md` et `m6.md`, section 7) : chaque file `X` a
  `x-dead-letter-exchange = dropflow.events.dlx`, `x-dead-letter-routing-key = X.dlq` et sa DLQ `X.dlq`.
  M4 déclare ses deux files avec **exactement** les arguments de M3 (M3 déclare aussi `m4.orders.confirmed`) :
  sinon RabbitMQ refuse la seconde déclaration (`PRECONDITION_FAILED`).
- En cas d'erreur, M4 fait un NACK sans requeue : RabbitMQ déplace le message dans `m4.orders.confirmed.dlq`
  ou `m4.exchange.approved.dlq`.
- `EXCHANGE_APPROVED` (M6) : M4 lit `exchangeId`, `orderId` (id M3 en texte, ex. `"12"`), `merchantId`,
  `replacementProductId`, `replacementSku` (la taille à expédier) et `quantity`. Sans `replacementSku` ou avec un
  `orderId` non numérique, le message part en DLQ.
- `ORDER_CONFIRMED` (M3) : `orderId` arrive en texte (`"99"`), Jackson le lit en `Long` ; `variantSku` est stocké.
  M4 lit aussi la liste optionnelle `items` (`productId`, `variantSku`, `quantity`), que M3 n'envoie pas encore
  (voir `Documentation/contracts/m4.md`, section 6.1).
- Les anciennes files (`dropflow.orders.confirmed`, `dropflow.exchanges.approved`, `dropflow.logistics.dlq`) et
  l'ancien exchange `dropflow.events` ne sont plus utilisés par M4. Ne les supprimer qu'après accord de l'équipe
  (M5 lie encore sa file à `dropflow.events`).

## Vérifié en local (10/12/2026)

| Test | Résultat |
|---|---|
| Build + tests M4 (Boot 3.5.6) | 8/8 OK |
| Eureka + Gateway + Config Server du dépôt (`develop`) | `LOGISTIQUE-SERVICE` UP, `GET /api/logistics/parcels` et `/pickups` = 200 via la Gateway |
| M3 → RabbitMQ → M4 | commande confirmée dans M3 → collecte créée automatiquement dans M4 |
| Test asynchrone | M4 arrêté, commande confirmée, M4 relancé → message consommé, colis créé |
