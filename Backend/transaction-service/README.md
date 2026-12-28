# M5 — Transaction Service

## Runtime configuration

The service registers in Eureka as `transactions-service` and listens on `8084` by default. Eureka is disabled for standalone development unless enabled explicitly.

| Variable | Local default | Docker value / purpose |
|---|---|---|
| `SERVER_PORT` | `8084` | HTTP port |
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
| `M5_WALLET_ACCESS_ENABLED` | `false` | `false` until mappings are validated |
| `EUREKA_URL` | `http://localhost:8761/eureka` | `http://eureka-server:8761/eureka` |
| `DROPFLOW_DELIVERY_API_TOKEN` | unset (delivery HTTP settlements fail closed) | set only for the trusted delivery integration |
| `SWAGGER_ENABLED` | `false` | `false` unless protected access is configured |

The datasource keeps `spring.jpa.hibernate.ddl-auto=validate`. Local startup uses localhost; container-to-container connections must use Compose service names. The existing RabbitMQ exchanges, queues, routing keys and dead-letter configuration are unchanged.

## Database setup and preservation

No SQL migration is run automatically by Spring Boot.

### New, empty Docker database

1. Start only the dedicated database: `docker compose --profile infra up -d m5-db`.
2. Confirm it is healthy: `docker compose --profile infra ps m5-db`.
3. Apply `src/main/resources/db/manual/V0__create_empty_transaction_schema.sql` to the **empty** `dropflow_transactions` database.
4. Apply `V1__reconcile_transaction_history_and_record_payout_movements.sql` only after reviewing its inserts and unique indexes against the empty schema. It is idempotent but writes financial history.
5. Apply `V2__create_keycloak_wallet_identity_mappings.sql` to provision empty, persistent mapping tables. It inserts no mappings and creates no wallets.
6. Start M5 and verify Hibernate's `validate` succeeds.

Example from the repository root (use the same `M5_DB_USER` / `M5_DB_PASSWORD` values as Compose):

```powershell
Get-Content .\Backend\transaction-service\src\main\resources\db\manual\V0__create_empty_transaction_schema.sql | docker compose --profile infra exec -T m5-db psql -U dropflow -d dropflow_transactions
Get-Content .\Backend\transaction-service\src\main\resources\db\manual\V1__reconcile_transaction_history_and_record_payout_movements.sql | docker compose --profile infra exec -T m5-db psql -U dropflow -d dropflow_transactions
Get-Content .\Backend\transaction-service\src\main\resources\db\manual\V2__create_keycloak_wallet_identity_mappings.sql | docker compose --profile infra exec -T m5-db psql -U dropflow -d dropflow_transactions
```

If a non-default database user is configured, replace `dropflow` in the `psql -U` arguments. These commands pipe SQL into the container and do not remove or recreate volumes.

### Existing Windows development database

Do **not** run V0, drop/recreate the database, reset a schema, or remove Docker volumes. Back up the database first, inspect the live schema and history, and have the M5 owner review whether V1 has already been applied before considering it. V1 inserts reconciliation records into `transaction_history`; never run it automatically. V2 is additive, but should only be applied after the team has approved its mapping model.

`merchant_id` and `supplier_id` in Keycloak are currently text identifiers (`mrc_007`, `sup_001`); M5 wallet ownership uses numeric `Long` values. The service contracts inspected in M1/M3 also treat these external IDs as strings. No verified mapping source was found in repository code or contracts, and the local database could not be queried from this environment. The V2 tables are therefore empty and the Next.js wallet/payout proxy remains disabled pending database inspection and team approval.

V2 stores an approved mapping from Keycloak `sub` and the unchanged text attribute to an **existing** wallet; foreign keys reject mappings to nonexistent wallets. An administrator with database access can register the reviewed values, for example:

```sql
INSERT INTO merchant_wallet_identity_mappings (keycloak_subject, keycloak_merchant_id, merchant_id)
VALUES ('<verified-keycloak-sub>', '<existing-merchant_id>', <verified-existing-M5-merchant-id>);

INSERT INTO supplier_wallet_identity_mappings (keycloak_subject, keycloak_supplier_id, supplier_id)
VALUES ('<verified-keycloak-sub>', '<existing-supplier_id>', <verified-existing-M5-supplier-id>);
```

On every wallet/history/payout request, the backend verifies the signed JWT's `sub` and existing text `merchant_id` or `supplier_id` claim against the persistent row, then verifies the requested numeric wallet ID against that same row. Numeric `m5_merchant_id` and `m5_supplier_id` claims are not trusted or used. Do not create placeholder wallets or convert text IDs to numbers. Only after the mappings are reviewed and present should `M5_WALLET_ACCESS_ENABLED=true` be set for both the backend and frontend; the backend default is fail-closed.

## Authentication and authorization

M5 is a stateless Keycloak OAuth2 resource server. It validates JWT signatures from the configured JWKS endpoint and validates the issuer and token timestamps. Existing `realm_access.roles` values control access: `ADMIN` for commissions, refunds, and settlement reads; `MERCHANT` for merchant wallet operations; and `SUPPLIER` for supplier wallet/history. Wallet and payout requests additionally require the exact persisted subject + text-ID + numeric-wallet mapping. Unlisted routes and roles are denied.

The delivery settlement POST endpoints remain guarded by `TrustedDeliverySource` and `DROPFLOW_DELIVERY_API_TOKEN`, distinct from user JWTs. Swagger remains disabled by default and requires an ADMIN JWT when enabled.

## HTTP API

The controllers expose:

| Method | Path | Purpose |
|---|---|---|
| `GET` | `/api/transactions/merchant/{merchantId}/wallet` | Merchant wallet (`WalletResponseDTO`) |
| `GET` | `/api/transactions/merchant/{merchantId}/history` | Merchant transaction history |
| `POST` | `/api/transactions/merchant/{merchantId}/payout` | Request payout (`PayoutRequestDTO`) |
| `GET` | `/api/transactions/merchant/{merchantId}/payouts` | Merchant payout statuses |
| `GET` | `/api/transactions/supplier/{supplierId}/wallet` | Supplier wallet |
| `GET` | `/api/transactions/supplier/{supplierId}/history` | Supplier income history |
| `GET` | `/api/transactions/platform/commissions` | Platform commission total |
| `POST` | `/api/transactions/settlements` | Internal trusted-delivery settlement |
| `POST` | `/api/transactions/refunds` | Refund (`RefundRequestDTO`) |
| `POST` | `/api/settlements` | Internal trusted-delivery settlement |
| `GET` | `/api/settlements/{orderId}` | Settlement result |
| `GET` | `/api/settlements/{orderId}/status` | Settlement status |
| `POST` | `/api/transactions/settlements/delivered` | Internal trusted-delivery settlement |

Settlement POST endpoints require `X-Dropflow-Delivery-Token`, checked by `TrustedDeliverySource`. They are not part of the Next.js M5 proxy; a Keycloak user access token is not a substitute for this delivery token. The API error body is `ApiErrorResponse` (`timestamp`, `status`, `error`, `message`); validation failures return 400, trust failures 403, missing wallet/settlement 404, and financial conflicts 409.

Springdoc is compatible with the project's Spring Boot 4.2.0 and is disabled by default. Enable it only in a protected development environment with `SWAGGER_ENABLED=true`:

- `http://localhost:8084/swagger-ui.html`
- `http://localhost:8084/v3/api-docs`

When enabled, the documentation endpoints require an ADMIN JWT. Do not expose them publicly in production.

## Tests

Three test classes start the full Spring context with `ddl-auto=validate`, so `mvnw test` needs a dedicated PostgreSQL database with V0, V1 and V2 applied. There is deliberately no fallback to the development database: without these variables, those tests fail with "Unable to determine Dialect without JDBC metadata".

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
$env:SERVER_PORT = "8084"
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
docker compose --profile infra up -d
docker compose --profile all up -d --build transaction-service
```

The database alone is exposed on host port `5438`; M5 listens on `8084`. The schema scripts above must be applied before the service can pass `ddl-auto=validate`.
