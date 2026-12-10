# M4 — Intégration avec l'infrastructure DropFlow Hub (Eureka, API Gateway, Config Server, RabbitMQ)

Responsable : Eya Frikha — **Service de logistique et d'exécution (M4)** : collecte, emballage, bordereaux, expédition.

```
 Client / Front  --->  API Gateway (8080)  --lb://logistique-service-->  M4 (8084)
                              |                                            ^
                        Eureka (8761) <---- inscription ----  M4, Gateway  | ORDER_CONFIRMED (routing key order.confirmed)
                        Config Server (8888) : configuration commune       |
 M3 Commandes (8083) --- publie sur l'exchange dropflow.events ---> file dropflow.orders.confirmed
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
| Stack | Java 17 · Spring Boot 3.5.x · Spring Cloud 2025.0.x | Java 17 · Boot 3.5.6 · Cloud 2025.0.0 |

Aucune modification de la Gateway, d'Eureka ou du Config Server n'est nécessaire : la route M4 existe déjà.

## Lancer en local

Ordre : RabbitMQ → `eureka-server` → `config-server` → `api-gateway` → M4.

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
- http://localhost:8080/api/logistics/parcels → 200 (réponse de M4 **via la Gateway**)
- juste après le démarrage, la Gateway peut répondre 503 (`No servers available for service: logistique-service`)
  pendant ~30 s, le temps de rafraîchir sa liste Eureka.

## RabbitMQ (connexion avec M3)

- M4 écoute `dropflow.orders.confirmed` (clé `order.confirmed`, publiée par M3) et `dropflow.exchanges.approved`
  (clé `exchange.approved`, M6) sur l'exchange topic `dropflow.events`.
- M4 publie `shipment.delivered` (PARCEL_DELIVERED, pour M5), `shipment.status.updated` et `shipment.failed`.
- Les files consommées sont des files durables **simples** (sans argument `x-dead-letter-*`), déclarées comme M3 :
  RabbitMQ refuse deux déclarations différentes d'une même file (`PRECONDITION_FAILED`). En cas d'erreur, le
  consommateur republie le message dans `dropflow.logistics.dlq` (via `dropflow.events.dlx`) avec la raison.
- Si une ancienne file existe avec des arguments DLX : la supprimer une fois dans http://localhost:15672 > Queues.

## Vérifié en local (10/12/2026)

| Test | Résultat |
|---|---|
| Build + tests M4 (Boot 3.5.6) | 8/8 OK |
| Eureka + Gateway + Config Server du dépôt (`develop`) | `LOGISTIQUE-SERVICE` UP, `GET /api/logistics/parcels` et `/pickups` = 200 via la Gateway |
| M3 → RabbitMQ → M4 | commande confirmée dans M3 → collecte créée automatiquement dans M4 |
| Test asynchrone | M4 arrêté, commande confirmée, M4 relancé → message consommé, colis créé |
