# M2 — Integration Service (`m2-integration-service`)

> Responsable : **Youssef Jaouani** · Port **8082** · PostgreSQL (JSONB) · RabbitMQ · Microservice « technologie avancée »
> Fiche : [`Documentation/Fiches/03-M2-integration-service.md`](../../Documentation/Fiches/03-M2-integration-service.md)

M2 connecte les boutiques e-commerce (Shopify, WooCommerce) à DropFlow : il reçoit leurs **webhooks** de commande,
conserve le **payload brut** (JSONB), le **normalise**, **vérifie chaque SKU auprès de M1** (`m1-product-service`)
puis publie **`EXTERNAL_ORDER_IMPORTED`** pour M3 (commandes / call center). M2 ne possède pas l'agrégat Commande
et ne touche pas au stock : M3 réserve / décrémente auprès de M1 après la confirmation téléphonique.

## Architecture

```mermaid
sequenceDiagram
    participant B as Boutique (Shopify / WooCommerce)
    participant GW as API Gateway :8080
    participant M2 as integration-service :8082
    participant DB as PostgreSQL (JSONB)
    participant MQ as RabbitMQ (dropflow.events.topic)
    participant M1 as m1-product-service :8081
    participant M3 as M3 Orders & Call Center

    B->>GW: POST /api/webhooks/{shopId}/orders + signature HMAC
    GW->>M2: lb://integration-service (Eureka)
    M2->>M2: vérifie HMAC-SHA256 (401 si faux)
    M2->>DB: payload brut (idempotent : boutique + id externe)
    M2->>MQ: WEBHOOK_RECEIVED (webhooks.received)
    M2-->>B: 202 Accepted
    MQ->>M2: m2.webhooks.received
    M2->>M2: adaptateur de la plateforme → commande normalisée
    M2->>M1: OpenFeign GET /api/products/sku/{sku} (jeton SERVICE, circuit breaker)
    alt SKU connus, actifs, stock disponible suffisant
        M2->>DB: IMPORTED (+ productId de M1 par ligne)
        M2->>MQ: EXTERNAL_ORDER_IMPORTED (orders.imported)
        MQ->>M3: m3.orders.imported
    else SKU inconnu / inactif / stock insuffisant
        M2->>DB: REJECTED
        M2->>MQ: WEBHOOK_SYNC_FAILED (→ m7.webhooks.sync-failed)
    else M1 indisponible (3 essais : +1 s, +2 s)
        M2->>MQ: message → m2.webhooks.received.dlq
        M2->>DB: QUARANTINED + WEBHOOK_SYNC_FAILED
        Note over M2: POST /api/integrations/shops/{id}/sync rejoue la quarantaine
    end
```

### Ce qui fait de M2 le service « technologie avancée »

| Technique | Où |
|---|---|
| Webhooks signés **HMAC-SHA256**, comparaison en temps constant | `adapter/WebhookSignature` |
| **Pattern Adapter** par plateforme (format et en-tête de signature différents) | `adapter/ShopifyAdapter`, `adapter/WooCommerceAdapter` |
| Payload brut en **JSONB**, requêtable | `domain/RawOrder` |
| **Idempotence** à la réception (contrainte unique) et à la consommation | `WebhookService`, `OrderImportService.startAttempt` |
| Réponse **202** immédiate, import **asynchrone** par RabbitMQ | `WebhookService` → `messaging/WebhookReceivedListener` |
| **OpenFeign** par nom Eureka, jeton **client_credentials**, **circuit breaker** Resilience4j | `client/ProductStockClient`, `ProductStockClientConfig` |
| Publication fiable : **publisher confirms** + **mandatory**, `messageId = eventId` | `messaging/EventPublisher` |
| **Retry** (3 essais, backoff exponentiel) puis **dead-letter queue** + **quarantaine** | `messaging/QuarantineRecoverer` |
| Noms RabbitMQ en configuration (`dropflow.messaging.*`), aucun en dur | `messaging/MessagingProperties` |

## API (via la Gateway, `http://localhost:8080`)

| Méthode | URI | Codes | Rôle |
|---|---|---|---|
| POST | `/api/webhooks/{shopId}/orders` | 202, 200 (doublon), 400, 401, 404, 409 | Public, signature HMAC |
| POST | `/api/integrations/shops` | 201, 400, 409 | ADMIN, MERCHANT |
| GET | `/api/integrations/shops` | 200 | ADMIN et SUPPORT (toutes), MERCHANT (les siennes) |
| GET / PATCH | `/api/integrations/shops/{id}` | 200, 404 | lire, activer / désactiver ; 404 pour la boutique d'un autre e-commerçant |
| PUT | `/api/integrations/shops/{id}` | 200, 400, 404, 409 | nom et domaine ; ADMIN, MERCHANT |
| DELETE | `/api/integrations/shops/{id}` | 204, 404, 409 | seulement sans commande reçue ; ADMIN, MERCHANT |
| GET | `/api/integrations/shops/{id}/orders?status=` | 200, 404 | RECEIVED, IMPORTED, REJECTED, QUARANTINED |
| POST | `/api/integrations/shops/{id}/sync` | 202, 404 | rejoue la quarantaine |
| GET | `/api/integrations/shops/{id}/logs`, `/api/integrations/logs` | 200 | journal |
| GET | `/api/integrations/orders/{id}` | 200, 404 | détail + payload brut |

Rôles `ADMIN`, `MERCHANT` (alias `ECOMMERCANT`), `SUPPORT`. Swagger : <http://localhost:8082/api/integrations/swagger-ui.html>

## Événements RabbitMQ

Conventions communes (voir `Documentation/contracts/m2-integration-service.md`) : exchange `dropflow.events.topic`, files durables avec
`x-dead-letter-exchange = dropflow.events.dlx` et `x-dead-letter-routing-key = <file>.dlq`, JSON plat persistant.

| Événement | Clé | File | Consommateur |
|---|---|---|---|
| `WEBHOOK_RECEIVED` | `webhooks.received` | `m2.webhooks.received` | M2, M7 |
| `EXTERNAL_ORDER_IMPORTED` | `orders.imported` | `m3.orders.imported` (déclarée aussi par M2) | M3 |
| `WEBHOOK_SYNC_FAILED` | `webhooks.sync-failed` | `m7.webhooks.sync-failed` (déclarée aussi par M2) | M7 |

Exemple complet d'`EXTERNAL_ORDER_IMPORTED` : voir la fiche M2. Chaque ligne porte le `productId` de M1,
nécessaire à M3 pour `PUT /api/products/{id}/deduct`.

## Chapitre 7 — l'atelier RabbitMQ appliqué au projet

| Atelier (Job → Candidat) | DropFlow (M2 → M3) |
|---|---|
| Producer : `JobProducer` publie après `JobService.create()` | M2 : `EventPublisher` publie `EXTERNAL_ORDER_IMPORTED` après la vérification par M1 |
| Consumer : `JobConsumer`, `@RabbitListener(queues = "jobQueue")` | M3 : `@RabbitListener(queues = "m3.orders.imported")` (contrat : `Documentation/contracts/m2-integration-service.md`) |
| `jobQueue` durable, déclarée côté consommateur | `m3.orders.imported` durable, déclarée par M2 **et** par M3 (idempotent) |
| Exchange par défaut, message `String` | Exchange **topic**, clé `orders.imported`, message JSON |
| Aucun appel REST entre Job et Candidat | Aucun appel REST de M2 vers M3 |
| Étape 4 : arrêter Candidat, créer un Job, voir le message *Ready* | Tant que M3 ne consomme pas, les commandes importées restent *Ready* dans `m3.orders.imported` (console RabbitMQ ou `demo/peek-queue.sh`) |

## Lancer

Prérequis : Docker (RabbitMQ), JDK 17, Maven.

```bash
cp .env.example .env
docker compose up -d rabbitmq m2-db           # RabbitMQ (console http://localhost:15672, dropflow/dropflow) + PostgreSQL de M2
cd Backend
for m in config-server eureka-server api-gateway m2-integration-service; do (cd $m && mvn -q -DskipTests package); done
m2-integration-service/demo/start-local.sh    # config, Eureka, simulateur M1, M2 (profil local), Gateway
m2-integration-service/demo/demo.sh           # scénario webhooks via la Gateway
m2-integration-service/demo/peek-queue.sh     # messages en attente (défaut : m3.orders.imported)
m2-integration-service/demo/stop-local.sh
```

Le profil **`local`** de M2 utilise H2 et désactive Keycloak (pratique pour la démonstration) ; sans ce profil, M2 utilise
PostgreSQL (`m2-db`, port 5437) et Keycloak (`http://localhost:8180/realms/dropflow`, client `m2-integration-service`).
Tant que le vrai M1 n'est pas dans le dépôt, `demo/M1ContractSimulator.java` imite **seulement** son contrat
`GET /api/products/sku/{sku}` et s'enregistre dans Eureka sous le nom `produits-service`.

### Démontrer la résilience (M1 en panne)

1. Arrêter M1 (ou le simulateur), puis envoyer un webhook (`demo/send-webhook.sh`) : 3 essais, statut `QUARANTINED`,
   message dans `m2.webhooks.received.dlq`, événement `WEBHOOK_SYNC_FAILED`.
2. Relancer M1, puis `POST /api/integrations/shops/{id}/sync` : la commande passe `IMPORTED`.

## Tests

```bash
mvn -f Backend/m2-integration-service/pom.xml test     # 21 tests
```

| Classe | Tests | Ce qu'elle prouve |
|---|---:|---|
| `WebhookSignatureTest` | 3 | HMAC conforme à `openssl`, secret / corps altérés refusés |
| `PlatformAdaptersTest` | 3 | Shopify et WooCommerce donnent la même commande normalisée |
| `OrderImportServiceTest` | 7 | import, stock insuffisant, SKU inconnu, produit archivé, M1 en panne (retry), quarantaine, idempotence |
| `ProductStockClientContractTest` | 3 | vrai client Feign contre un serveur qui répond comme M1 : 200, 404 = SKU inconnu, 500 = indisponible, jeton `Bearer` envoyé |
| `WebhookControllerTest` | 5 | contrat HTTP 202 / 200 / 401 / 404, webhook public mais gestion protégée |

## Limites et perspectives

- Publication RabbitMQ après la transaction : un **outbox transactionnel** garantirait l'envoi en cas de crash entre les deux.
- M3 doit consommer `m3.orders.imported` selon le contrat de `Documentation/contracts/m2-integration-service.md`.
- Ajouter une plateforme (TikTok Shop) = une classe `PlatformAdapter`.
