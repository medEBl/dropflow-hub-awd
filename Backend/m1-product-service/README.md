# M1 — Product & Stock Service (`m1-product-service`)

Microservice **M1** de DropFlow Hub : catalogue B2B, variantes (SKU), stock partagé et réservations de quota par marchand.
Il **remplace** `catalog-service` + `inventory-service` (archivés dans `Backend/_legacy/`).

**Swagger UI** : <http://localhost:8081/swagger-ui.html> — spécification OpenAPI : <http://localhost:8081/v3/api-docs>.

**Jeu de données de test** : `python scripts/seed-demo-data.py` (rejouable, passe par l'API ; voir le README racine, §8.9).

**Collection Postman** : `postman/` (scénario de 24 requêtes avec tests, sans secret) — voir le README racine, §8.9 ; traçabilité avec la présentation : `Documentation/Fiches/03-M1-product-stock-service.md`.

**Dépôt d'équipe DropFlow Hub** : nom Eureka `produits-service` (route `lb://produits-service` de leur Gateway), realm Keycloak, démarrage sans Config Server (`M1_CONFIG_IMPORT`, dossier `config/`) et contrat OpenAPI exporté (`docs/m1-openapi.json`) : voir `docs/dropflow-hub-compatibility.md`.
Cliquer sur **Authorize** et coller un jeton Keycloak (`scripts/get-token.ps1`). Voir README racine §8.4.

La documentation de référence (responsabilités, modèle MongoDB, API REST, topologie et contrats RabbitMQ, cycle de vie des
réservations, retry / DLQ, sécurité, Docker, tests, écarts connus) est la section **« 8. M1 — Product & Stock Service »**
du [README racine](../../README.md#8-m1--product--stock-service). Ce fichier ne contient que les commandes du module.

| | |
|--|--|
| Port | `8081` (surcharge : `SERVER_PORT`) |
| Base | MongoDB `m1_product_db` (collections `products`, `stock_reservations`, `stock_movements`, `stock_deductions`, `processed_operations`) |
| Messagerie | RabbitMQ — échange `dropflow.events.topic` (Kafka n'est plus utilisé par M1) |
| Pile | Java 21, Spring Boot 3.4.5, Spring Cloud 2024.0.1 (Config Server, Eureka), Spring Data MongoDB, Spring AMQP |

## Démarrer en développement (M1 depuis l'IDE / Maven)

```powershell
# 1. depuis la racine du dépôt : infrastructure nécessaire à M1
Copy-Item .env.example .env
docker compose --profile infra up -d m1-db rabbitmq keycloak

# 2. Config Server puis Eureka (profil spring de compose, ou depuis l'IDE), puis M1
mvn -f Backend/m1-product-service/pom.xml spring-boot:run
```

Console RabbitMQ : <http://localhost:15672> (identifiants `RABBITMQ_USER` / `RABBITMQ_PASSWORD` du `.env`).

## Tests

```powershell
mvn -f Backend/m1-product-service/pom.xml test      # unitaires + web (sans Docker)
mvn -f Backend/m1-product-service/pom.xml verify    # + intégration *IT : MongoDB et RabbitMQ réels via Testcontainers (Docker requis)
```

Sans Docker, les classes `*IT` sont **ignorées** (signalées « skipped », jamais « passed »).
