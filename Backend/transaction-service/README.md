# M5 — Transaction Service

Endpoints, events and settlement rules: [contract](../../Documentation/contracts/m5.md).

## Runtime configuration

The service registers in Eureka as `transactions-service` and listens on `8085` by default. Eureka is disabled for standalone development unless enabled explicitly.

| Variable | Local default | Docker value / purpose |
|---|---|---|
| `SERVER_PORT` | `8085` | HTTP port |
| `DATABASE_URL` | `jdbc:postgresql://localhost:5432/dropflow_transactions` | `jdbc:postgresql://m5-db:5432/dropflow_transactions` |
| `DB_USERNAME` / `DB_PASSWORD` | Configurable local PostgreSQL credentials | `M5_DB_USER` / `M5_DB_PASSWORD` |
| `RABBITMQ_HOST` | `localhost` | `rabbitmq` |
| `RABBITMQ_PORT` | `5672` | `5672` |
| `RABBITMQ_USER` / `RABBITMQ_PASSWORD` | `dropflow` / `dropflow` | shared Compose variables |
| `RABBITMQ_VIRTUAL_HOST` | `/` | `/` |
| `EUREKA_CLIENT_ENABLED` | `false` | `true` |
| `EUREKA_REGISTER_WITH_EUREKA` / `EUREKA_FETCH_REGISTRY` | follow `EUREKA_CLIENT_ENABLED` | `true` |
| `KEYCLOAK_ISSUER` | `http://localhost:8180/realms/dropflow` | shared Compose issuer |
| `KEYCLOAK_JWKS` | `http://localhost:8180/realms/dropflow/protocol/openid-connect/certs` | `http://keycloak:8080/realms/dropflow/protocol/openid-connect/certs` |
| `CLIENT_ID` / `CLIENT_SECRET` | `m5-transaction-service` / its development secret | `M5_SERVICE_SECRET` |
| `KEYCLOAK_TOKEN_URI` | Keycloak on `localhost:8180` | Keycloak on `keycloak:8080` |
| `M3_URL` / `M1_URL` | empty: found in Eureka | set them to run without Eureka, e.g. `http://localhost:8083` |
| `COMMISSION_RATE` | `0.10` (of the margin) | used until a commission rule is added |
| `CONFIG_SERVER_URL` | `http://localhost:8888` (optional) | `http://config-server:8888` |
| `EUREKA_URL` | `http://localhost:8761/eureka` | `http://eureka-server:8761/eureka` |
| `DROPFLOW_DELIVERY_API_TOKEN` | unset (delivery HTTP settlements fail closed) | set only for the trusted delivery integration |
| `SWAGGER_ENABLED` | `true` | `false` to hide the documentation |

The datasource keeps `spring.jpa.hibernate.ddl-auto=validate`. Local startup uses localhost; container-to-container connections must use Compose service names.

## Database

Spring Boot never changes the schema (`ddl-auto=validate`). Scripts are in `src/main/resources/db/manual`:

- **New database**: V0 only. Docker applies it by itself when the `m5-db` volume is created. Without Docker, run it on the empty database.
- **Database created by an older version**: back it up, apply V1 if it never was, then V2. V2 turns the numeric owner ids into text;
  its header explains how to rename them to the team's ids.

```powershell
Get-Content .\Backend\transaction-service\src\main\resources\db\manual\V2__use_team_text_ids_and_add_ledger.sql | docker compose exec -T m5-db psql -v ON_ERROR_STOP=1 -U dropflow -d dropflow_transactions
```

## Security

Roles come from the JWT's `realm_access.roles`; wallet owners from its `merchant_id` / `supplier_id` claims. Test users
(password = login): `finance1` (`FINANCE_AGENT`), `merchant1`, `supplier1`, `admin1`. Unlisted routes are denied.

`POST /api/settlements`, `/api/transactions/settlements` and `/api/transactions/settlements/delivered` take ready-made amounts and
are internal: they require `X-Dropflow-Delivery-Token` and are refused while `DROPFLOW_DELIVERY_API_TOKEN` is empty.

Swagger: `http://localhost:8080/api/transactions/swagger-ui.html` (page open to all, the calls need a JWT). `SWAGGER_ENABLED=false` turns it off.

## Tests

Three test classes start the full Spring context with `ddl-auto=validate`, so `mvnw test` needs a dedicated PostgreSQL database with V0 applied. There is deliberately no fallback to the development database: without these variables, those tests fail with "Unable to determine Dialect without JDBC metadata".

```powershell
$env:M5_TEST_DATABASE_URL = "jdbc:postgresql://localhost:5432/<dedicated-test-database>"
$env:M5_TEST_DB_USERNAME = "<test-user>"
$env:M5_TEST_DB_PASSWORD = "<test-password>"
.\mvnw.cmd test
```

RabbitMQ, Eureka and Keycloak are not required.

## Start commands

Standalone local mode (PostgreSQL and RabbitMQ must already be running; Eureka is optional):

```powershell
cd Backend\transaction-service
$env:SERVER_PORT = "8085"
$env:DATABASE_URL = "jdbc:postgresql://localhost:5432/dropflow_transactions"
$env:DB_USERNAME = "postgres"
$env:DB_PASSWORD = "<local-development-password>"
$env:RABBITMQ_HOST = "localhost"
$env:RABBITMQ_PORT = "5672"
$env:RABBITMQ_USER = "dropflow"
$env:RABBITMQ_PASSWORD = "dropflow"
$env:RABBITMQ_VIRTUAL_HOST = "/"
.\mvnw.cmd spring-boot:run
```

Docker infrastructure and all services:

```powershell
docker compose up -d rabbitmq keycloak m1-db m2-db m3-db m4-db m5-db m6-db m7-db
docker compose up -d --build transaction-service
```

The database alone is exposed on host port `5438`; M5 listens on `8085`.
