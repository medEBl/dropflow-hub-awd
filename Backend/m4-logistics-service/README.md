# M4 — Logistique & Fulfillment (`m4-logistics-service`)

**Projet :** DropFlow Hub — Module AWD, ESPRIT 2026-2027
**Microservice :** M4 Logistique & Dépôt (Membre 4)
**Stack :** Java 17 · Spring Boot 3.5.6 · Spring Data JPA · PostgreSQL · RabbitMQ · Eureka · Config Server · Swagger

Ce document explique **ce qui a été fait**, **comment le code fonctionne**, **les étapes suivies** et
**pourquoi chaque choix a été fait plutôt qu'un autre**. Il suit les slides 33 à 36 de la présentation
« DropFlow Hub — Validation 1 (Séance 4) » et les critères I1 à I4 de la grille d'évaluation.

---

## Sommaire

1. [Rôle du M4 dans DropFlow Hub](#1-rôle-du-m4-dans-dropflow-hub)
2. [Ce qui a été réalisé](#2-ce-qui-a-été-réalisé)
3. [Conformité avec la présentation](#3-conformité-avec-la-présentation)
4. [Les étapes suivies, et pourquoi](#4-les-étapes-suivies-et-pourquoi)
5. [Explication du code, couche par couche](#5-explication-du-code-couche-par-couche)
6. [Cycle de vie d'un colis](#6-cycle-de-vie-dun-colis)
7. [Contrat d'API REST](#7-contrat-dapi-rest)
8. [Événements RabbitMQ](#8-événements-rabbitmq)
9. [Résilience : que se passe-t-il en cas de panne ?](#9-résilience--que-se-passe-t-il-en-cas-de-panne-)
10. [Écarts assumés par rapport aux slides](#10-écarts-assumés-par-rapport-aux-slides)
11. [Lancer le service](#11-lancer-le-service)
12. [Tests](#12-tests)
13. [Préparer les questions de la validation](#13-préparer-les-questions-de-la-validation-i4)
14. [Suite prévue (S5 → S10)](#14-suite-prévue-s5--s10)

---

## 1. Rôle du M4 dans DropFlow Hub

Slide 33 : *« Orchestrer le travail de l'Agent Logistique : ramassage chez le fournisseur, emballage au
dépôt et remise au transporteur. »*

Dans le cycle de vie métier (slide 5), M4 intervient **après la confirmation de la commande** par le call
center (M3) et **avant le règlement financier** (M5) :

```
M2 Intégration ─► M3 Commandes ─(ORDER_CONFIRMED)─► M4 Logistique ─(PARCEL_DELIVERED)─► M5 Transactions
                                                      ▲
                       M6 Échanges ─(EXCHANGE_APPROVED)┘        M4 ─(SHIPMENT_STATUS_UPDATED)─► M7 Logs
```

- **Acteurs :** Agent logistique (rôle JWT `LOGISTICS_AGENT`), Fournisseur (`SUPPLIER`, sur ses collectes).
- **Données propres (slide 12) :** collectes fournisseur (`PickupRequest`) et colis (`Shipment`).
- **Base :** PostgreSQL `logistics_db`, dédiée à M4 (slide 13).
- **Communique avec :** M3, M5, M6, M7, en **asynchrone** via RabbitMQ (slides 14, 15, 35) ; un seul appel **synchrone**, vers M3, pour l'adresse du client (§9).

---

## 2. Ce qui a été réalisé

| Élément | Fichier(s) |
|---|---|
| Projet Maven Spring Boot qui compile et démarre | `pom.xml`, `LogisticsApplication.java` |
| Modèle de données du diagramme de classes (slide 33) | `entity/` |
| 5 endpoints du contrat (slide 35) + 4 endpoints de suivi | `controller/` |
| Logique métier et transitions d'état | `service/LogisticsService.java`, `entity/Shipment.java` |
| Consommation de `ORDER_CONFIRMED` et `EXCHANGE_APPROVED` avec ACK manuel | `service/LogisticsEventConsumer.java` |
| Publication de `PARCEL_DELIVERED` et `SHIPMENT_STATUS_UPDATED` | `producer/LogisticsEventProducer.java` |
| Topologie RabbitMQ (exchange topic, files durables, dead-letter queue) | `config/RabbitMQConfig.java` |
| Erreurs normalisées (400 / 404 / 409) | `exception/` |
| Documentation Swagger | `config/OpenApiConfig.java` et annotations des contrôleurs |
| Enregistrement Eureka + Config Server + Actuator | `application.properties` |
| Tests d'intégration (sans PostgreSQL ni RabbitMQ) | `src/test/...` |
| PostgreSQL + RabbitMQ + M4 en local avec Docker (`postgres:16-alpine`, `rabbitmq:3-management`, `eclipse-temurin:17-jre`) | `docker-compose.yml` |

Arborescence identique au modèle `m3-order-callcenter` (aucun `mvnw`, `.mvn`, `Dockerfile`, ni package `mapper/` ou `messaging/`).
La documentation (`README.md`, `DEMO.md`, PDF) est rangée à part dans `Documentation/M4-logistics/`.

```
m4-logistics-service/
├── mock/                  messages RabbitMQ prêts à publier (ORDER_CONFIRMED, EXCHANGE_APPROVED, invalide) + setup M5/M7
├── postman/               M4-Logistics.postman_collection.json (23 requêtes)
├── src/
│   ├── main/java/com/dropflow/logistics/
│   │   ├── LogisticsApplication.java
│   │   ├── client/        OrderClient (OpenFeign vers M3), repli et relais du token
│   │   ├── config/        RabbitMQConfig, OpenApiConfig, LogisticsProperties (Config Server)
│   │   ├── controller/    PickupController, ParcelController, CarrierController
│   │   ├── dto/           requêtes / réponses HTTP (records Java)
│   │   ├── entity/        Shipment, PickupRequest, Carrier, Package, QualityCheck
│   │   ├── enums/         ShipmentStatus, PickupStatus, CarrierType, CheckResult, ShipmentType
│   │   ├── event/         messages RabbitMQ consommés / publiés
│   │   ├── exception/     InvalidStateException, ResourceNotFoundException, GlobalExceptionHandler
│   │   ├── producer/      LogisticsEventProducer (publication après commit)
│   │   ├── repository/    interfaces Spring Data JPA
│   │   └── service/       LogisticsService, LogisticsEventConsumer (@RabbitListener), LogisticsMapper
│   ├── main/resources/    application.properties (PostgreSQL + section profil demo H2)
│   └── test/              LogisticsApiIntegrationTest + application.properties (H2)
├── docker-compose.yml
└── pom.xml
```

> **Le projet d'exemple** (`codeSource_correctionProsit`, microservices `job` et `candidat`) a servi de
> **modèle d'organisation** : découpage en couches `controller / service / repository / dto / exception`,
> erreurs au format `ProblemDetail`, Swagger, Eureka, Actuator, tests MockMvc sur H2. Le **métier**, lui,
> est entièrement celui du M4 : rien n'a été copié du domaine « offres d'emploi ».

---

## 3. Conformité avec la présentation

| Slide | Ce que dit la présentation | Où c'est dans le code |
|---|---|---|
| 13 | M4 → **PostgreSQL**, « cohérence des états d'expédition » | `application.properties` (`logistics_db`), contraintes `UNIQUE` dans `Shipment` |
| 15 | Exchange topic `dropflow.events.topic`, files durables par service, **ACK manuel + idempotence**, **retry → dead-letter queue** | `RabbitMQConfig`, `LogisticsEventConsumer`, colonne `source_event_key` |
| 19 | Séquence : `ORDER_CONFIRMED` → `SupplierPickup (TO_COLLECT)` → collect → pack (bordereau) → ship (`IN_TRANSIT`) → `PARCEL_DELIVERED` vers M5 | `LogisticsService` + transitions de `Shipment` |
| 33 | Classes `Shipment`, `Carrier`, `PickupRequest`, `Package`, `QualityCheck` et leurs multiplicités ; méthodes `schedulePickup()`, `dispatch()`, `markDelivered()` | `entity/` (mêmes noms de méthodes) |
| 33 | Unicité des numéros de bordereau (`trackingNumber`) | `@UniqueConstraint uk_shipment_tracking` |
| 34 | Entrées : `ORDER_CONFIRMED` (M3), `EXCHANGE_APPROVED` (M6) ; sorties : `PARCEL_DELIVERED` (M5), `SHIPMENT_STATUS_UPDATED` (M7) | `event/`, `LogisticsEventConsumer`, `LogisticsEventProducer` |
| 35 | Les 5 endpoints et leurs codes de statut | `PickupController`, `ParcelController` |
| 35 | « Découplage total » : aucune indisponibilité externe ne bloque l'entrepôt | collecte, emballage, expédition et livraison n'appellent personne ; seul le bordereau lit M3, avec un repli (§9) |
| 35 | « ACK manuel uniquement après insertion PostgreSQL » | `acknowledge-mode=manual` + `basicAck` après le commit |
| 36 | JSON de `pack` (`logisticsAgentId`, `carrierName`, `packageWeightGrams`) → `201 {trackingNumber: "TN-994812", status: "PACKED"}` | `PackRequest`, `PackResponse`, format `TN-` + 6 chiffres |
| 36 | JSON de `PARCEL_DELIVERED` (`orderId`, `trackingNumber`, `codCollected`, `deliveredAt`) sur `dropflow.parcels.delivered` | `ParcelDeliveredEvent` |
| 6 | Cas alternatifs M4 : produit indisponible à la collecte, livraison échouée | `collect` avec `productAvailable=false` → `ANOMALY` ; `PUT /parcels/{id}/fail` → `FAILED` |
| 6 | Échange : nouveau colis | `EXCHANGE_APPROVED` → colis `EXCHANGE_REPLACEMENT` |
| 47 | Dossier `Backend/m4-logistics-service/` | nom du projet Maven |
| 48 | Java 17, Spring Boot 3, Spring Cloud, RabbitMQ, Docker | `pom.xml`, `docker-compose.yml` |

---

## 4. Les étapes suivies, et pourquoi

### Étape 1 — Lire le cahier des charges, la grille et la présentation

La grille précise : *« À ce stade, les projets des microservices sont créés dans le dépôt, mais leur logique
métier n'est pas attendue »*, et le critère **I3** demande un projet qui **compile et démarre**.
J'ai quand même codé la logique du M4, parce que :

- elle **prouve que la conception tient** (les slides 33-36 deviennent du code qui passe des tests) ;
- elle aide à répondre aux questions **I1 / I2 / I4** : chaque choix peut être montré dans le code ;
- elle reste **limitée au périmètre du M4** : pas de PDF, prévu plus tard (la sécurité Keycloak a été ajoutée ensuite, voir §7).

### Étape 2 — Créer le projet avec la même stack que le reste de l'équipe

- **Spring Boot 3.5.6 + Spring Cloud 2025.0.0** : la pile annoncée dans le README du dépôt (Boot 3.5.x, Cloud 2025.0.x), comme M3, ce qui garantit
  la compatibilité avec la Gateway et Eureka du cours.
- **Java 17** : version imposée (slide 48).
- **Même structure que `m3-order-callcenter`** : `client / config / controller / dto / entity / enums / event / exception / producer / repository / service`, plus `mock/` et `postman/` à la racine ; chaque membre retrouve ses repères d'un service à l'autre.

### Étape 3 — Traduire le diagramme de classes en entités JPA

| Classe UML (slide 33) | Entité Java | Relation codée |
|---|---|---|
| `Shipment` | `Shipment` | entité centrale |
| `Carrier` 1 — 0..* `Shipment` | `Carrier` | `@ManyToOne` côté `Shipment` |
| `PickupRequest` 1 — 1 `Shipment` | `PickupRequest` | `@OneToOne` |
| `Package` ◆ 1 — 1 `Shipment` (composition) | `Package` | `@OneToOne(cascade = ALL, orphanRemoval = true)` : le paquet n'existe pas sans son colis |
| `QualityCheck` 0..* — 1 `Shipment` | `QualityCheck` | `@OneToMany` / `@ManyToOne` |
| `ShipmentStatus`, `PickupStatus`, `CarrierType`, `CheckResult` | package `enums/` | `@Enumerated(EnumType.STRING)` |

**Pourquoi `EnumType.STRING` et pas `ORDINAL` ?** En base on lit `IN_TRANSIT` et non `3` ; et ajouter
une valeur à l'enum ne décale pas les anciennes lignes.

**Pourquoi des références logiques (`orderId`, `merchantId`, `productId`, `supplierId`) sans clé étrangère ?**
Ces objets appartiennent à M3 et M1. Une clé étrangère obligerait à partager les bases, ce qui est interdit
(« une base par microservice », critère E3). M4 garde seulement l'identifiant (slide 21 : « référence logique »).

### Étape 4 — Mettre les règles métier DANS l'entité `Shipment`

Les méthodes `schedulePickup()`, `markCollected()`, `pack()`, `dispatch()`, `markDelivered()`,
`markFailed()`, `markAnomaly()` vérifient l'état courant avant de le changer.

**Pourquoi pas de simples setters `setStatus(...)` ?** Avec un setter, n'importe quel code pourrait passer un
colis de `TO_COLLECT` à `DELIVERED` sans l'emballer. Ici, une étape physique sautée lève
`InvalidStateException`, transformée en **HTTP 409 Conflict**, ce qui correspond au `409` de `ship`
dans le contrat de la slide 35. C'est aussi la traduction directe des méthodes du diagramme UML.

### Étape 5 — Écrire le contrat REST de la slide 35

- **DTO en `record` Java** : immuables et courts. Les entités JPA ne sortent jamais du service : on peut
  changer la base sans casser l'API.
- **Bean Validation** (`@NotBlank`, `@Positive`) sur `PackRequest` : un poids négatif renvoie un **400**,
  comme prévu dans le contrat.
- **`ProblemDetail` (RFC 7807)** : toutes les erreurs ont le même format JSON, comme dans le projet d'exemple.
- **Corps optionnel** pour `collect` et `deliver` : l'agent peut juste cliquer « collecté » / « livré »
  depuis l'interface sans remplir de formulaire.

### Étape 6 — Brancher RabbitMQ (cœur du M4)

M4 est **100 % événementiel** (slide 35). Choix faits :

| Choix | Pourquoi | Alternative écartée |
|---|---|---|
| **Exchange `topic` `dropflow.events.topic`** | Un seul exchange pour la plateforme ; chaque consommateur choisit ses routing keys. M7 peut tout écouter avec `#`. | Exchange `direct` par service : il faudrait connaître chaque consommateur à l'avance. |
| **Une file durable par consommateur** (`m4.orders.confirmed`, `m4.exchange.approved`) | Si M4 est arrêté, les messages attendent dans la file (slide 31 : « RabbitMQ conserve l'événement… jusqu'au retour de M4 »). | File non durable : messages perdus au redémarrage du broker. |
| **ACK manuel après le commit** | Le message n'est retiré de la file que lorsque le colis est réellement en base. Si M4 plante entre les deux, RabbitMQ le redélivre. | ACK automatique : un crash après réception = commande perdue. |
| **Idempotence par `source_event_key` UNIQUE** (`ORDER-1042`, `EXCHANGE-19`) | Un message peut être redélivré. Le doublon est détecté et acquitté sans créer un deuxième colis. | Ne rien faire : deux colis pour une commande. |
| **Dead-letter queue `m4.orders.confirmed.dlq`** | Un message invalide (ex. sans `orderId`) est mis de côté pour analyse au lieu de bloquer la file ou d'être perdu. | `requeue=true` : le message en erreur reviendrait en boucle. |
| **Messages en JSON** (`Jackson2JsonMessageConverter`) | Lisibles dans la console RabbitMQ et par n'importe quel langage. | Sérialisation Java : illisible, liée aux classes Java. |
| **Publication après commit** (`TransactionSynchronization.afterCommit`) | On n'annonce jamais à M5 une livraison qui aurait été annulée (rollback) en base. | Publier dans la transaction : M5 pourrait créditer un marchand pour un colis non livré. |

### Étape 7 — Gérer les cas alternatifs de la slide 6

- **Produit indisponible ou refusé à la collecte** : `PUT /pickups/{id}/collect` avec
  `"productAvailable": false` → collecte `FAILED`, colis `ANOMALY`, événement `SHIPMENT_STATUS_UPDATED`
  pour que M3 alerte l'agent et le e-commerçant.
- **Livraison échouée** : `PUT /parcels/{id}/fail` → colis `FAILED`, publié sur la routing key
  `shipment.failed` (slide 15 : « shipment.delivered / failed »), pour que M5 trace les frais.
- **Échange approuvé** : `EXCHANGE_APPROVED` → colis `EXCHANGE_REPLACEMENT` avec COD = 0. À la livraison,
  **pas** de `PARCEL_DELIVERED` : il n'y a rien à répartir financièrement.

### Étape 8 — Configuration Spring Cloud

- `@EnableDiscoveryClient` + Eureka : la Gateway route `/api/logistics/**` vers `lb://logistique-service`.
- `spring.config.import=optional:configserver:...` : branché sur le Config Server mais **optionnel**, pour
  que le service démarre même s'il n'est pas lancé (critère I3 : « compile et démarre »).
- Identifiants (BD, RabbitMQ) lus depuis des **variables d'environnement** avec valeurs par défaut
  (slide 17 : « secrets hors du code »).
- **Port 8084** : M4 → 8084, comme M1 → 8081, M2 → 8082, etc.

### Étape 9 — Tests automatisés

Tests d'intégration sur **H2 en mode PostgreSQL**, avec `RabbitTemplate` simulé (mock) : n'importe qui
peut lancer les tests (IntelliJ → Maven → Lifecycle → test) sans Docker. Voir §12.

---

## 5. Explication du code, couche par couche

Le parcours d'une requête : **Controller → Service → Entity / Repository → (après commit) Producer**.

### `entity/Shipment.java` — le colis

- `forOrder(...)` / `forExchange(...)` : **méthodes de fabrique** qui créent un colis à partir d'un
  événement, avec la bonne clé d'idempotence (`ORDER-<id>` ou `EXCHANGE-<id>`).
- `requireStatus(expected, action)` : garde commune à toutes les transitions ; lève une exception si l'état
  ne convient pas.
- `pack(...)` ajoute le contrôle qualité, associe le transporteur et le paquet, enregistre le
  `trackingNumber` et passe en `PACKED`.
- `markDelivered(codCollected)` : si le livreur ne précise pas le montant encaissé, on prend le `codAmount`
  reçu de M3.

### `service/LogisticsService.java` — la logique métier

- `@Transactional` sur la classe : chaque méthode publique est **une transaction**. Les modifications
  d'entités sont enregistrées automatiquement au commit (pas besoin de `save()` après une transition).
- `createShipmentForOrder` / `createShipmentForExchange` : appelées par le consommateur RabbitMQ.
  Contrôle des champs obligatoires, idempotence, création du colis et de sa collecte.
- `collect` : collecte normale ou anomalie selon `productAvailable`.
- `pack` : trouve ou crée le transporteur (`Carrier`), crée le `Package` et le `QualityCheck`,
  génère un numéro `TN-xxxxxx` unique. `flush()` force la vérification de la contrainte UNIQUE tout de suite.
- `deliver` : publie `PARCEL_DELIVERED` **seulement** pour un colis de commande.
- `label` : bordereau texte (le PDF est prévu plus tard).
- `newTrackingNumber()` : tire au hasard (`SecureRandom`) et réessaie en cas de collision. La contrainte
  UNIQUE en base reste le dernier filet de sécurité.

### `service/LogisticsEventConsumer.java` — entrée asynchrone

```java
@RabbitListener(queues = "m4.orders.confirmed")
public void onOrderConfirmed(OrderConfirmedEvent event, Channel channel,
                             @Header(AmqpHeaders.DELIVERY_TAG) long deliveryTag)
```

`handle(...)` applique la même politique aux deux listeners :

| Résultat | Action RabbitMQ |
|---|---|
| succès (ou doublon détecté) | `basicAck` → message retiré |
| `DataIntegrityViolationException` (deux copies traitées en même temps) | `basicAck` (c'est un doublon) |
| toute autre erreur | `basicNack(requeue=false)` → **dead-letter queue** |

### `producer/LogisticsEventProducer.java` — sortie asynchrone

Si une transaction est en cours, l'envoi est **reporté après le commit**. Si RabbitMQ est indisponible,
l'erreur est **journalisée sans faire échouer la requête** : l'agent peut continuer à travailler.

### `config/RabbitMQConfig.java`

Déclare l'exchange topic, les deux files de M4 (avec leur dead-letter), leurs bindings et le convertisseur
JSON. M4 **ne déclare pas les files des autres services** : M5 déclare `dropflow.parcels.delivered` et la lie
à `shipment.delivered` ; M7 lie sa file à `#`. Chaque service est ainsi propriétaire de ses files.

### `controller/` — l'API REST

`PickupController` (`/api/logistics/pickups`) et `ParcelController` (`/api/logistics/parcels`) ne
contiennent aucune logique : ils valident l'entrée (`@Valid`), appellent le service et choisissent le code
HTTP (`201 Created` pour `pack`). Les annotations `@Operation` et `@ApiResponse` alimentent Swagger.

### `exception/GlobalExceptionHandler.java`

| Exception | HTTP |
|---|---|
| `ResourceNotFoundException` | 404 |
| `InvalidStateException` (étape sautée) | 409 |
| `DataIntegrityViolationException` | 409 |
| `MethodArgumentNotValidException` (validation) | 400 + détail par champ |
| JSON illisible, paramètre invalide | 400 |

### `service/LogisticsMapper.java`

Conversion entité → DTO, appelée **à l'intérieur** de la transaction (sinon les relations `LAZY` ne
pourraient plus être chargées, car `open-in-view=false`).

### `repository/`

Interfaces Spring Data JPA. Les requêtes `search(...)` utilisent `join fetch` pour charger colis et
transporteur en une requête (évite le problème N+1) et un filtre de statut optionnel
(`:status is null or ...`).

---

## 6. Cycle de vie d'un colis

```mermaid
stateDiagram-v2
    [*] --> TO_COLLECT : ORDER_CONFIRMED (M3)\nou EXCHANGE_APPROVED (M6)
    TO_COLLECT --> COLLECTED : PUT /pickups/{id}/collect
    TO_COLLECT --> ANOMALY : collect avec productAvailable=false
    COLLECTED --> PACKED : POST /parcels/{id}/pack (bordereau TN-xxxxxx)
    PACKED --> IN_TRANSIT : PUT /parcels/{id}/ship
    IN_TRANSIT --> DELIVERED : PUT /parcels/{id}/deliver → PARCEL_DELIVERED (M5)
    IN_TRANSIT --> FAILED : PUT /parcels/{id}/fail → shipment.failed
    DELIVERED --> [*]
```

Chaque transition publie aussi `SHIPMENT_STATUS_UPDATED` (journal M7).

---

## 7. Contrat d'API REST

Base : `http://localhost:8084` (ou via la Gateway `http://localhost:8080`).

**Endpoints de la slide 35**

| Méthode | URI | Rôle métier | Codes |
|---|---|---|---|
| GET | `/api/logistics/pickups?status=TO_COLLECT` | Lister les collectes fournisseurs à faire | 200 |
| PUT | `/api/logistics/pickups/{id}/collect` | Confirmer l'enlèvement chez le fournisseur | 200, 404, 409 |
| POST | `/api/logistics/parcels/{id}/pack` | Valider l'emballage et générer le bordereau | **201**, 400, 404, 409 |
| PUT | `/api/logistics/parcels/{id}/ship` | Remettre au transporteur | 200, 404, **409** |
| PUT | `/api/logistics/parcels/{id}/deliver` | Valider livraison et encaissement COD | 200, **404**, 409 |

**Endpoints ajoutés** (suivi + cas alternatifs ; ils ne modifient pas le contrat ci-dessus)

| Méthode | URI | Rôle | Codes |
|---|---|---|---|
| GET | `/api/logistics/parcels?status=` | Lister / filtrer les colis | 200 |
| GET | `/api/logistics/parcels/{id}` | Suivre un colis | 200, 404 |
| PUT | `/api/logistics/parcels/{id}/fail` | Livraison échouée (slide 6) | 200, 400, 404, 409 |
| GET | `/api/logistics/parcels/{id}/label` | Bordereau d'expédition, avec l'adresse du client | 200, 404, 409 |
| GET | `/api/logistics/parcels/{id}/recipient` | Client à livrer, lu chez M3 | 200, 404, 503 |
| GET, POST | `/api/logistics/carriers` | Lister, ajouter un transporteur | 200, **201**, 400, 409 |
| GET, PUT, DELETE | `/api/logistics/carriers/{id}` | Lire, modifier, supprimer un transporteur | 200, **204**, 400, 404, 409 |

**Exemple (slide 36)**

```http
POST /api/logistics/parcels/88/pack
Content-Type: application/json

{ "logisticsAgentId": "agt_log_03", "carrierName": "Aramex Tunisie", "packageWeightGrams": 450 }
```
```json
201 Created
{ "parcelId": 88, "trackingNumber": "TN-994812", "status": "PACKED",
  "carrierName": "Aramex Tunisie", "labelUrl": "/api/logistics/parcels/88/label" }
```

Exemple d'erreur (colis pas encore emballé) :
```json
409 Conflict
{ "type": "about:blank", "title": "Invalid parcel status", "status": 409,
  "detail": "Cannot ship parcel 88: status is COLLECTED, expected PACKED" }
```

### Sécurité (Keycloak)

Chaque requête porte un token du realm `dropflow` (`Authorization: Bearer …`), mêmes règles que M3 et M6.

| Endpoint | Rôles |
|---|---|
| `GET /parcels`, `GET /parcels/{id}` | `LOGISTICS`, `ADMIN`, `AGENT`, `SUPPORT`, `FINANCE_AGENT`, `SERVICE`, `MERCHANT` (ses colis seulement, sinon 404) |
| `GET /pickups`, `PUT /pickups/{id}/collect`, `POST /parcels/{id}/pack`, `GET /parcels/{id}/label`, `/recipient`, `/carriers/**`, `PUT /parcels/{id}/ship`, `/deliver`, `/fail` | `LOGISTICS`, `ADMIN` |
| `/actuator/health`, `/actuator/info`, `/actuator/prometheus`, Swagger | sans token |

- Pas de token, token expiré ou invalide : **401**. Token valide mais mauvais rôle : **403** (RFC 7807).
- L'agent enregistré est celui du token (`preferred_username`) ; `logisticsAgentId` du corps est ignoré.
- `SECURITY_ENABLED=false` désactive la sécurité (démo de M4 seul). C'est le défaut du profil `demo` uniquement.

### Écran web (`Frontend/app/logistics`)

`http://localhost:3000/logistics` : colis par étape, recherche, fiche d'un colis, bordereau imprimable. `LOGISTICS` et `ADMIN` ont
les boutons d'action ; les autres rôles consultent. Les appels passent par `/api/m4/**` (Next.js), qui ajoute le token Keycloak et
appelle la Gateway ; `M4_API_URL=http://localhost:8084` dans `Frontend/.env.local` vise M4 en direct.

Documentation interactive : **http://localhost:8080/api/logistics/swagger-ui/index.html** (via la Gateway ; en direct : même chemin sur le port 8084) (bouton **Authorize** : `logistic1`, client `dropflow-swagger`)

---

## 8. Événements RabbitMQ

Exchange : `dropflow.events.topic` (topic, durable).

| Sens | Événement | Routing key | File | Émetteur → Destinataire |
|---|---|---|---|---|
| Consommé | `ORDER_CONFIRMED` | `orders.confirmed` | `m4.orders.confirmed` | M3 → M4 |
| Consommé | `EXCHANGE_APPROVED` | `exchange.approved` | `m4.exchange.approved` | M6 → M4 |
| Publié | `PARCEL_DELIVERED` | `shipment.delivered` | `dropflow.parcels.delivered` (file de M5) | M4 → M5, M7 |
| Publié | `SHIPMENT_STATUS_UPDATED` | `shipment.status.updated` | file de M7 | M4 → M7 (et M3) |
| Publié | `SHIPMENT_STATUS_UPDATED` (status `FAILED`) | `shipment.failed` | M5 / M7 | M4 → M5, M7 |
| Erreurs | message rejeté (NACK) | — | `m4.orders.confirmed.dlq`, `m4.exchange.approved.dlq` (via `dropflow.events.dlx`) | — |

```json
// Consommé — ORDER_CONFIRMED (m3.md §7). orderId en texte, supplierId et items optionnels
// (items : tous les articles et leur quantité, demandé à M3 ; sans lui, seul le premier article est connu).
{ "eventId": "evt_3d77…", "event": "ORDER_CONFIRMED", "source": "M3", "orderId": "99",
  "merchantId": "mrc_007", "productId": "prd_584460c6ec1d", "variantSku": "M3TEST-HOOD-BLK-M-3938",
  "codAmount": 59.00, "timestamp": "2026-12-19T17:51:46Z" }

// Consommé — EXCHANGE_APPROVED (m6.md §7). Champs lus par M4 ; les autres sont ignorés.
{ "eventType": "EXCHANGE_APPROVED", "eventId": "b74f7bf9-…", "exchangeId": 9, "orderId": "12",
  "merchantId": "mrc_007", "replacementProductId": "prd_tshirt_l", "replacementSku": "TSHIRT-L", "quantity": 1 }

// Publié — PARCEL_DELIVERED (slide 36)
{ "event": "PARCEL_DELIVERED", "orderId": 1042, "trackingNumber": "TN-994812",
  "codCollected": 129.00, "deliveredAt": "2026-11-14T16:40:00Z" }

// Publié — SHIPMENT_STATUS_UPDATED
{ "event": "SHIPMENT_STATUS_UPDATED", "source": "M4", "parcelId": 88, "orderId": 1042,
  "trackingNumber": "TN-994812", "status": "IN_TRANSIT", "reason": null,
  "timestamp": "2026-11-14T10:05:00Z" }
```

**Aligné avec l'équipe** (`Documentation/contracts/m3.md`, `m5.md`, `m6.md`, `m7.md`) : M3 publie `orders.confirmed`
et déclare `m4.orders.confirmed` ; M6 publie `exchange.approved` ; M5 lie `dropflow.parcels.delivered` à
`shipment.delivered` ; M7 lie `m7.shipments` à `shipment.#`. Toutes les files suivent la convention DLQ `X.dlq`.

---

## 9. Résilience : que se passe-t-il en cas de panne ?

(Critère I2 : « comportement prévu si un service appelé est indisponible »)

| Panne | Comportement de M4 |
|---|---|
| **M3 arrêté** | Collecte, emballage, expédition et livraison continuent. Le bordereau est imprimé sans l'adresse ; `GET /parcels/{id}/recipient` répond 503. Si la moitié des derniers appels échouent (dès 5 appels), le circuit s'ouvre : réponse immédiate, nouvel essai 20 s plus tard. |
| **M6 arrêté** | Aucun impact : M4 ne l'appelle jamais. |
| **Config Server arrêté** | M4 démarre avec les mêmes valeurs par défaut (`application.properties`). |
| **M5 arrêté** | `PARCEL_DELIVERED` attend dans la file durable de M5. Le livreur valide la livraison normalement. |
| **M4 arrêté** | `ORDER_CONFIRMED` reste dans `m4.orders.confirmed` jusqu'à son redémarrage (ACK manuel). |
| **M4 plante pendant le traitement** | Pas d'ACK → RabbitMQ redélivre → l'idempotence évite le doublon. |
| **Message invalide** | NACK → dead-letter queue, la file principale n'est pas bloquée. |
| **RabbitMQ arrêté** | Les endpoints REST marchent toujours (données en PostgreSQL) ; l'échec de publication est journalisé. Limite connue, corrigée plus tard par le pattern **Outbox** (comme M2, slide 27). |
| **PostgreSQL arrêté** | Le consommateur échoue avant l'ACK → message rejeté en DLQ, rien n'est perdu ; les endpoints renvoient 500. |

**Pourquoi un seul appel OpenFeign ?** Le travail d'entrepôt ne doit pas dépendre de la disponibilité d'un autre
service : commande, produit et montant COD **arrivent dans l'événement** et sont copiés dans `logistics_db`. Le nom et
l'adresse du client n'y sont pas. M4 les demande à M3 au moment d'imprimer (`client/OrderClient`), donc toujours à jour,
et ne stocke pas ces données personnelles. L'appel utilise le nom Eureka `commandes-service`, transmet le token de
l'appelant et passe par un circuit breaker Resilience4j.

### Configuration centralisée

`Backend/config-server/src/main/resources/config/logistique-service.yml` : poids maximal d'un colis, délais Feign, réglages
du circuit breaker. Visible sur http://localhost:8888/logistique-service/default. Le fichier est dans l'image du Config
Server : après un changement, reconstruire `config-server`, puis redémarrer M4.

### Chaîne CI/CD

`.github/workflows/m4-ci.yml`, à chaque push ou pull request qui touche M4 : tests, image Docker, démarrage réel avec
PostgreSQL et RabbitMQ jusqu'à l'état *healthy*, puis 401 sans token. Sur `develop` et `main`, l'image est ensuite publiée
sur `ghcr.io`.

---

## 10. Écarts assumés par rapport aux slides

La présentation contient quelques détails qui ne concordent pas entre eux. Voici les choix faits et leur
justification, à mentionner à l'oral si on vous pose la question :

| Point | Slide | Choix dans le code | Raison |
|---|---|---|---|
| Identifiants `UUID` dans le diagramme de classes | 33 | `Long` auto-incrémenté | Les JSON des slides 32 et 36 utilisent `orderId: 1042` et `/parcels/88` : on respecte le **contrat d'API**, qui est ce que voient les autres services. |
| `weightKg: Decimal` | 33 | `weightGrams: Integer` | Le JSON de la slide 36 envoie `packageWeightGrams: 450` ; un entier évite les erreurs d'arrondi. |
| Classe `Package` | 33 | `Package` (nom gardé) | Même nom que `java.lang.Package` : `LogisticsService` l'importe explicitement pour éviter l'ambiguïté. |
| Diagramme d'architecture (slide 16) : « M5 Logistics :8085 » | 16 | port **8084** | Le diagramme vient d'une ancienne numérotation (8 services). Les slides 11-13 et 47 fixent M4 = Logistique. À corriger sur le diagramme. |
| `supplierId` absent du JSON `ORDER_CONFIRMED` | 32 | champ optionnel | `PickupRequest` en a besoin pour savoir chez qui collecter ; M3 peut l'ajouter sans casser le contrat. |
| Statut « SupplierPickup » | 19 | classe `PickupRequest` | Nom du diagramme de classes (slide 33). |

---

## 11. Lancer le service

Le guide de démonstration détaillé (commandes et phrases à dire) est dans [DEMO.md](DEMO.md).
Toutes les commandes se tapent **depuis le dossier du service**
`C:\ProjetWeb\dropflow-hub-awd\Backend\m4-logistics-service`.

| | Parcours A — PC actuel | Parcours B — Docker complet |
|---|---|---|
| Base | H2 en mode PostgreSQL (profil `demo`) | PostgreSQL 16 (conteneur `m4-logistics-db`, identifiants dans `.env`) |
| RabbitMQ | service Windows « RabbitMQ » | conteneur `rabbitmq` |
| M4 | IntelliJ, configuration « M4 Logistique (demo) » | conteneur `eclipse-temurin:17-jre` qui exécute le jar |
| Maven | panneau Maven d'IntelliJ | dans l'image Docker (`docker compose up -d --build`) |

> Sur ce PC, `mvn` et `.\mvnw.cmd` ne sont pas reconnus par PowerShell : c'est attendu. Maven est
> intégré à IntelliJ (pas dans le PATH Windows) et il n'y a pas de Maven Wrapper (racine identique au
> modèle M3). Docker Desktop est installé (29.5.2) : il sert au parcours B.

### Parcours A — mon PC actuel (sans Docker ni `mvn` global)

1. Vérifier le dossier et RabbitMQ :
   ```powershell
   pwd
   ```
   ```powershell
   Get-Service RabbitMQ
   ```
   Attendu : le dossier du service, et `Running` (sinon `Start-Service RabbitMQ` dans un PowerShell administrateur).
2. Tests : panneau **Maven** → `m4-logistics-service` → **Lifecycle** → **test** → `Tests run: 8, Failures: 0`.
3. Lancement : configuration **« M4 Logistique (demo) »** → ▶. Elle passe `-Dspring.profiles.active=demo`,
   qui active la section `demo` de `application.properties` (H2 dans `~/dropflow-data/`, console `/h2-console`, Eureka désactivé).
4. Tests manuels : PowerShell (`curl.exe` pour l'API de RabbitMQ, `Invoke-RestMethod` pour l'API de M4),
   Swagger http://localhost:8084/api/logistics/swagger-ui/index.html, console RabbitMQ http://localhost:15672 (guest / guest),
   ou la collection Postman `postman/M4-Logistics.postman_collection.json`.

### Parcours B — environnement Docker complet (testé sur ce PC)

```powershell
docker --version
```
```powershell
docker compose version
```
```powershell
docker compose pull
```
```powershell
docker images
```
Puis : arrêter le M4 d'IntelliJ (le jar est construit dans l'image par `docker compose up -d --build`), et
dans un PowerShell administrateur :
```powershell
Stop-Service RabbitMQ
```
```powershell
docker compose up -d
```
```powershell
docker compose ps
```
```powershell
docker compose logs -f m4-logistics-service
```
Fin : `docker compose down` (ou `down -v` pour vider la base), puis `Start-Service RabbitMQ` (admin).
Le détail, les résultats attendus et la variante « ports décalés » (sans arrêter RabbitMQ Windows) sont dans
[DEMO.md](DEMO.md), section 2 bis.

Variante : `docker compose up -d logistics-db rabbitmq`, puis M4 lancé depuis IntelliJ **sans** profil
(Run sur `LogisticsApplication`) : il utilise alors PostgreSQL via `localhost:5432`.

### Adresses utiles

- Swagger : http://localhost:8084/api/logistics/swagger-ui/index.html
- Santé : http://localhost:8084/actuator/health
- Console RabbitMQ : http://localhost:15672 (guest / guest)
- Console H2 (parcours A) : http://localhost:8084/h2-console, JDBC URL `jdbc:h2:file:~/dropflow-data/logistics_db`, user `sa`

Eureka (8761) et le Config Server (8888) sont **optionnels** pour lancer M4 seul : le service démarre
sans eux (import `optional:configserver:`).

### Docker : quelles images, pour quoi faire ?

**Une image** est un modèle figé (système + logiciel) téléchargé depuis Docker Hub ; **un conteneur** est
une instance qui tourne à partir de cette image. `docker compose up` télécharge les images au premier lancement.

**1. Images du `docker-compose.yml` de M4** (tout ce qu'il faut pour faire tourner M4 seul) :

| Service | Image | Rôle | Ports |
|---|---|---|---|
| `logistics-db` | `postgres:16-alpine` | base dédiée `logistics_db` (Database per Service), volume `logistics-data` | 5432 |
| `rabbitmq` | `rabbitmq:3-management` | broker AMQP + console web de gestion | 5672, 15672 |
| `m4-logistics-service` | construite par le `Dockerfile` (Maven, puis `eclipse-temurin:17-jre`) | microservice M4 | 8084 |

Les ports côté Windows sont paramétrables (`POSTGRES_PORT`, `RABBITMQ_AMQP_PORT`, `RABBITMQ_UI_PORT`,
`M4_PORT`, valeurs par défaut 5432 / 5672 / 15672 / 8084) ; à l'intérieur du réseau Docker, M4 joint
`logistics-db:5432` et `rabbitmq:5672` grâce aux variables `DB_URL`, `RABBITMQ_HOST`, `RABBITMQ_PORT` lues par
`application.properties`. Images récupérées et vérifiées sur ce PC : `postgres:16-alpine` (435 Mo),
`rabbitmq:3-management` (392 Mo), `eclipse-temurin:17-jre` (433 Mo).

Le `Dockerfile` compile le jar avec Maven puis ne garde que le JRE, comme les autres services de l'équipe :
rien à compiler avant. M4 est aussi dans le `docker-compose.yml` racine (`m4-db` sur le port 5439,
`m4-logistics-service` sur 8084, profil `all`). Variante `-alpine` pour PostgreSQL : image plus
légère, même moteur. `rabbitmq:3-management` : la balise `-management` inclut la console web.

**2. Images de l'écosystème DropFlow Hub** (docker-compose global de l'équipe, S9) :

| Composant | Image (indicative) | Responsable | M4 en dépend ? |
|---|---|---|---|
| Eureka Server | jar Spring Boot de l'équipe dans `eclipse-temurin:17-jre` | infrastructure commune | non pour démarrer (désactivé en local) |
| API Gateway | idem | infrastructure commune | non (route `/api/logistics/**` vers M4) |
| Config Server | idem | infrastructure commune | non (import `optional`) |
| Keycloak | `quay.io/keycloak/keycloak` | infrastructure commune (S8) | oui, sauf si `SECURITY_ENABLED=false` (rôle `LOGISTICS`) |
| Base de Keycloak | `postgres:16-alpine` (instance séparée) | infrastructure commune | non |
| RabbitMQ partagé | `rabbitmq:3-management` | infrastructure commune | oui : en global, une seule instance pour tous |
| M1 à M7 | une image par microservice, chacun sa base | chaque membre | non (communication par événements) |

Ce qui relève **uniquement de M4** : son service, sa base `logistics_db`, ses files
(`m4.orders.confirmed`, `m4.exchange.approved`, `m4.orders.confirmed.dlq`). Le RabbitMQ du
compose M4 sert au développement isolé ; dans le compose global, M4 se branche sur le RabbitMQ commun
(variable `RABBITMQ_HOST`).

**3. Installer et vérifier Docker Desktop (Windows)**

1. Activer WSL 2 (PowerShell administrateur), puis redémarrer : `wsl --install`.
2. Installer Docker Desktop (docker.com), option « Use WSL 2 based engine », le lancer et attendre « Engine running ».
3. Vérifier (nouveau PowerShell) :
   ```powershell
   docker --version
   ```
   ```powershell
   docker compose version
   ```
   ```powershell
   docker run --rm hello-world
   ```
4. Conflits de ports : le service Windows RabbitMQ occupe 5672 / 15672 et le M4 d'IntelliJ occupe 8084.
   Les voir :
   ```powershell
   netstat -ano | Select-String ":5672 |:15672 |:8084 |:5432 " | Select-String LISTENING
   ```
   Solution standard : `Stop-Service RabbitMQ` (admin) avant `docker compose up`, `Start-Service RabbitMQ`
   après `docker compose down`. Autre solution : décaler les ports côté Windows
   (`$env:RABBITMQ_AMQP_PORT="5673"; $env:RABBITMQ_UI_PORT="15673"; $env:M4_PORT="8094"`).

> **Piège rencontré et corrigé :** `application.properties` contient deux documents séparés par `#---`
> (configuration par défaut + profil `demo`). Spring Boot **ignore** le séparateur si la ligne juste avant
> ou juste après est un commentaire : tout le fichier ne valait alors que pour le profil `demo`, et le
> conteneur (sans profil) refusait de démarrer (`No spring.config.import property has been defined`).
> Le séparateur est maintenant précédé d'une ligne vide et suivi de `spring.config.activate.on-profile=demo`.

---

## 12. Tests

IntelliJ : panneau **Maven** → `m4-logistics-service` → **Lifecycle** → **test**
(sur un poste où Maven est dans le PATH : `mvn test`).

Les tests tournent sur **H2 en mode PostgreSQL**. `RabbitTemplate` est remplacé par un mock et les listeners
sont appelés directement avec un `Channel` simulé : ni PostgreSQL, ni RabbitMQ, ni Eureka ne sont nécessaires.

| Test | Ce qu'il vérifie |
|---|---|
| `fullFlowFromOrderConfirmedToParcelDelivered` | Séquence complète de la slide 19 : ACK, collecte, emballage `201` + `TN-xxxxxx`, bordereau, `IN_TRANSIT`, `DELIVERED`, publication de `PARCEL_DELIVERED` avec le bon montant, 5 `SHIPMENT_STATUS_UPDATED` |
| `sameOrderConfirmedTwiceCreatesOnlyOneParcel` | Idempotence : message redélivré → 1 seul colis, les 2 messages acquittés |
| `invalidEventGoesToDeadLetterQueue` | Message sans `orderId` → `basicNack(requeue=false)`, jamais d'ACK |
| `cannotSkipPhysicalSteps` | Emballer / expédier / livrer dans le mauvais ordre → 409 |
| `errorCodesOfTheContract` | 404 (id inconnu) et 400 (validation, détail par champ) |
| `unavailableProductPutsParcelInAnomaly` | Cas alternatif « produit indisponible » → `ANOMALY` |
| `failedDeliveryIsPublishedOnShipmentFailed` | Cas alternatif « livraison échouée » → routing key `shipment.failed` |
| `exchangeApprovedCreatesReplacementParcelWithoutCod` | `EXCHANGE_APPROVED` → colis de remplacement, COD = 0 |
| `RecipientFromOrderServiceTest` | Appel vers un faux M3 : adresse, token transmis, 404, panne → 503 et bordereau sans adresse, circuit ouvert ; documentation sous `/api/logistics` |
| `CarrierCrudTest` | CRUD des transporteurs, nom unique, suppression refusée s'il est utilisé |
| `LogisticsApiSecurityTest` | 401 sans token, 403 selon le rôle, colis d'un autre marchand invisibles |

---

## 13. Préparer les questions de la validation (I4)

- **Contexte borné ?** M4 couvre tout ce qui est *physique* : collecter, vérifier, emballer, expédier,
  livrer. Il ne sait ni confirmer une commande (M3), ni calculer un profit (M5), ni gérer un stock (M1).
- **Pourquoi PostgreSQL ?** Transactions ACID et contraintes `UNIQUE` (`trackingNumber`, idempotence),
  données très structurées (statuts, dates, montants). MongoDB n'apporterait rien ici : pas de schéma variable.
- **Une base par service ?** `logistics_db` n'est lue que par M4. Les autres données (commande, produit)
  arrivent par événement et sont référencées par leur identifiant, sans clé étrangère.
- **Gateway et Eureka ?** M4 s'enregistre dans Eureka sous `logistique-service` ; la Gateway route
  `/api/logistics/**` vers `lb://logistique-service`, vérifie le JWT Keycloak et répartit la charge
  entre les instances.
- **Synchrone ou asynchrone ?** Asynchrone pour tout ce qui fait avancer le workflow : M3 n'a pas à attendre
  que l'entrepôt soit prêt, et une panne de M5 ne bloque pas la livraison. Le synchrone (OpenFeign) sert
  quand on a besoin d'une réponse immédiate : M3 → M1 pour le stock, M4 → M3 pour l'adresse à imprimer.
- **Que se passe-t-il si un message arrive deux fois ?** Voir `source_event_key` (§4, étape 6).
- **Pourquoi publier après le commit ?** Pour ne jamais annoncer un événement qui a été annulé en base.

---

## 14. Suite prévue (S5 → S10)

| Séance | Travail M4 |
|---|---|
| S5 | Route Gateway `/api/logistics/**` ; vérifier l'enregistrement Eureka |
| S6 | Fait : appel OpenFeign vers M3 (adresse du client), circuit breaker Resilience4j et repli |
| S7 | Tests de bout en bout avec M3, M5, M6 et M7 sur le vrai RabbitMQ ; consommateur M4 dans M7 (slide 46) ; gestion de `order.cancelled` (annuler un colis pas encore expédié) |
| S8 | Fait : sécurité Keycloak (`SecurityConfig`), rôle `LOGISTICS`, agent lu dans le JWT |
| S9 | Service M4 (jar + `eclipse-temurin:17-jre`, déjà dans `docker-compose.yml`) repris dans le `docker-compose` global |
| Plus tard | Bordereau PDF (OpenPDF), pattern Outbox pour la publication, retry avec délai avant la DLQ |
