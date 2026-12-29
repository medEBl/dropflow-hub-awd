# Backend — DropFlow Hub

Un projet Maven par microservice, plus l'infrastructure Spring Cloud commune :

| Module | Port | Rôle |
|---|---|---|
| `config-server` | 8888 | Configuration centralisée de l'équipe (profil `native`, fichiers dans `config-server/src/main/resources/config/`) |
| `eureka-server` | 8761 | Découverte de services (module de Mouhamed, Spring Boot 4.2) |
| `api-gateway` | 8080 | Point d'entrée unique (module de Mouhamed), routes `lb://<service>` déclarées dans son `application.yml` |

## Ajouter un microservice
1. Créer `Backend/<service>/` (Spring Boot 3.5.x, Java 17, Spring Cloud 2025.0.x) avec `spring.application.name` et
   `spring.config.import: configserver:${CONFIG_SERVER_URL:http://localhost:8888}`.
2. Ajouter `config-server/src/main/resources/config/<service>.yml` (port du README, base, RabbitMQ…).
3. Vérifier que `spring.application.name` correspond au `lb://<nom>` de sa route dans `api-gateway/src/main/resources/application.yml`
   (ex. M2 → `integration-service`) et, si besoin, ajouter sa base et son service dans `docker-compose.yml`.

## Lancer en local
```bash
docker compose up -d rabbitmq keycloak m1-db m2-db m3-db m4-db m5-db m6-db m7-db          # RabbitMQ + Keycloak (realm dropflow, voir Backend/keycloak) + bases (M1, M2, M3, M6, M7)
cd Backend/config-server && mvn spring-boot:run
cd Backend/eureka-server && mvn spring-boot:run
cd Backend/api-gateway   && ./mvnw spring-boot:run
```
