# Fiche M2 — Integration Service (`m2-integration-service`)

| Élément | Valeur |
|---------|--------|
| Responsable | **Youssef Jaouani** |
| Rôle | Connexion des boutiques (Shopify, WooCommerce), réception des webhooks de commande, normalisation, vérification des SKU auprès de M1, transmission à M3 |
| Source de vérité | README du dépôt, présentation Validation 1 (slide M2) |
| Base de données | PostgreSQL (`m2_integration_db`), payload brut en **JSONB** ; H2 en profil `local` |
| Messagerie | RabbitMQ (exchange `dropflow.events.topic`, DLX `dropflow.events.dlx`) |
| Synchrone | OpenFeign → M1 `GET /api/products/sku/{sku}` (nom Eureka, jeton `SERVICE`, circuit breaker Resilience4j) |
| Port / Eureka | 8082 / `M2-INTEGRATION-SERVICE` |
| Documentation d'API | Swagger UI `http://localhost:8082/api/integrations/swagger-ui.html` · détails dans `Backend/m2-integration-service/README.md` |
| Propriété de la commande | **M3** : M2 est un adaptateur d'ingestion, il ne possède pas l'agrégat Commande |

## 1. Traçabilité : exigence → implémentation → preuve

| # | Exigence | Implémentation | Preuve |
|---|----------|----------------|--------|
| 1 | `POST /api/webhooks/{storeId}/orders` → **202** et payload sauvegardé | `WebhookController`, `WebhookService` ; réponse avant tout traitement | `WebhookControllerTest` ; démo `demo.sh` étape 2 |
| 2 | Webhooks multi-plateformes : Shopify, WooCommerce | pattern **Adapter** : `ShopifyAdapter`, `WooCommerceAdapter`, `PlatformAdapters` | `PlatformAdaptersTest` (3) |
| 3 | Authentifier un webhook sans JWT | HMAC-SHA256 Base64 du corps brut, secret par boutique, comparaison en temps constant ; `401` sinon | `WebhookSignatureTest` (3) ; démo étape 4 |
| 4 | Stockage des payloads hétérogènes en JSONB | `RawOrder.payload` (`@JdbcTypeCode(SqlTypes.JSON)`) | schéma Hibernate PostgreSQL ; `GET /api/integrations/orders/{id}` renvoie le brut |
| 5 | Pas de doublon si la boutique renvoie le webhook | contrainte unique `(shop_id, external_order_id)` → `200 duplicate:true` | `WebhookControllerTest` ; démo étape 3 |
| 6 | M2 → M1 : vérification SKU / `productId` | `ProductStockClient` (Feign `produits-service`, `dismiss404`) + jeton `client_credentials` | `ProductStockClientContractTest` (3) : 200, 404 = SKU inconnu, 500 = M1 indisponible, en-tête `Bearer` envoyé |
| 7 | Refuser une commande impossible à servir | SKU inconnu, produit non `ACTIVE`, variante inactive, `availableStock` insuffisant → `REJECTED` | `OrderImportServiceTest` (7) ; démo étape 6 |
| 8 | M2 → M3 : `EXTERNAL_ORDER_IMPORTED` sur RabbitMQ | `EventPublisher` : JSON plat (`eventId`, `event`, `source`, `timestamp`, `correlationId`), confirms + mandatory ; lignes avec `productId` de M1 | `OrderImportServiceTest` ; message lu dans `m3.orders.imported` |
| 9 | `WEBHOOK_SYNC_FAILED` | publié sur `webhooks.sync-failed` (file `m7.webhooks.sync-failed`) | message lu dans la file |
| 10 | Échec : retry 3× avec backoff puis dead-letter queue ; M1 indisponible → quarantaine + alerte | retry Spring AMQP (1 s, 2 s) → `QuarantineRecoverer` → `m2.webhooks.received.dlq` + `QUARANTINED` | `OrderImportServiceTest` ; test en direct (M1 arrêté) |
| 11 | Synchronisation boutique | `POST /api/integrations/shops/{id}/sync` rejoue la quarantaine | test en direct : `QUARANTINED` → `IMPORTED` après retour de M1 |
| 12 | Gateway, Eureka, Config Server | route `lb://integration-service` ; configuration `m2-integration-service.yml` | démo complète via `http://localhost:8080` |
| 13 | M3 consomme l'import | à faire par M3 : `@RabbitListener` sur `m3.orders.imported`, idempotent par `eventId` | messages *Ready* visibles dans la console RabbitMQ tant que M3 ne consomme pas |

## 2. Contrats

**API** (via la Gateway) : `POST /api/webhooks/{shopId}/orders` (public, HMAC) ; `POST|GET /api/integrations/shops`,
`GET|PATCH|PUT|DELETE /api/integrations/shops/{id}`, `GET /api/integrations/shops/{id}/orders?status=`,
`POST /api/integrations/shops/{id}/sync`, `GET /api/integrations/shops/{id}/logs`, `GET /api/integrations/orders/{id}`,
`GET /api/integrations/logs` (rôles `ADMIN`, `MERCHANT`, `SUPPORT`).
Un e-commerçant ne voit que ses boutiques, leurs commandes et leurs journaux (**404** pour celles d'un autre) ; `ADMIN` et
`SUPPORT` voient tout. Créer, modifier (`PUT` : nom, domaine) et supprimer : `ADMIN`, `MERCHANT`. `DELETE` répond **204**, ou
**409** si la boutique a déjà reçu une commande : on la désactive (`PATCH {"active": false}`) pour garder son historique.

**Événements** (exchange `dropflow.events.topic`, files durables avec DLQ sur `dropflow.events.dlx`) :

| Événement | Clé | File (déclarée aussi par M2) | Consommateur |
|---|---|---|---|
| `WEBHOOK_RECEIVED` | `webhooks.received` | `m2.webhooks.received` | M2 (import asynchrone), M7 |
| `EXTERNAL_ORDER_IMPORTED` | `orders.imported` | `m3.orders.imported` | M3 |
| `WEBHOOK_SYNC_FAILED` | `webhooks.sync-failed` | `m7.webhooks.sync-failed` | M7 |

```json
{ "eventId": "evt_a690…", "event": "EXTERNAL_ORDER_IMPORTED", "source": "M2", "importedOrderId": "bfe0…",
  "shopId": "11cf…", "merchantId": "7d2e…", "platform": "SHOPIFY", "externalOrderId": "5847291038742", "customerName": "Amine Ben Salah",
  "customerPhone": "+21622123456", "shippingCity": "Tunis", "currency": "TND", "totalAmount": 117.0, "cashOnDelivery": true,
  "lines": [ { "sku": "DW-TSHIRT-NOIR-M", "productId": "prd_…", "supplierId": "…", "quantity": 2, "unitPrice": 29.0 } ],
  "timestamp": "2026-12-10T13:57:12Z", "correlationId": "cor_bfe0…" }
```

## 3. Écarts et limites

- **Vrai M1 non lancé sur le poste de développement** (pas de Docker) : le contrat M2 → M1 est vérifié par
  `ProductStockClientContractTest` et, en démonstration sans Docker, par `demo/M1ContractSimulator.java`
  (simulateur du seul `GET /api/products/sku/{sku}`). Avec Docker, utiliser le vrai M1.
- **Keycloak** : realm `dropflow`, client confidentiel `m2-integration-service` (rôle `SERVICE`, grant `client_credentials`), à ajouter à l'export du realm quand Keycloak arrivera dans le dépôt.
- **Broker de développement** (`Backend/infrastructure/dev-broker`) : accepte les arguments `x-dead-letter-*` sans
  les appliquer ; M2 et M3 republient eux-mêmes vers leur DLQ, le comportement reste correct.
- **M3** affiche la commande importée ; la création de la commande et l'appel de confirmation restent à faire
  (`TODO M3` dans `ImportedOrderListener`).
- **Outbox** : la publication suit la transaction base de données ; un outbox transactionnel garantirait l'envoi en cas de crash entre les deux.
