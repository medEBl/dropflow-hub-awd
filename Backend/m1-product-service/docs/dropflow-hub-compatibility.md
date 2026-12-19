# M1 — compatibility with the DropFlow Hub team repository

Checked on 2026-12-10 against `medEBl/dropflow-hub-awd` (`develop`: `api-gateway`, `eureka-server`, README port table).

## Ports and names

| Item | Team repo | M1 | Status |
|---|---|---|---|
| API Gateway | 8080, `api-gateway` | calls it via `/api/products/**` | OK |
| M1 HTTP port | 8081 | 8081 (`SERVER_PORT`) | OK |
| Eureka | 8761, `eureka-server` | `http://localhost:8761/eureka` (`EUREKA_URL`) | OK |
| Config Server | 8888 (not in the repo yet) | `CONFIG_SERVER_URL`, default 8888 | see "Without a Config Server" |
| Keycloak | 8180 | 8180 | realm differs, see below |
| RabbitMQ | 5672 / 15672 | 5672 | OK |
| MongoDB (M1 only) | not listed | 27017, database `m1_product_db` | own database, no clash |
| **Gateway route `m1-produits`** | `lb://produits-service`, `Path=/api/products/**` | registers in Eureka as **`produits-service`** | **fixed, was `m1-product-service`** |

The Gateway resolves `lb://<name>` through the Eureka **VIP address**, not only the application name. M1 therefore sets
`eureka.instance.appname`, `virtual-host-name` and `secure-virtual-host-name` to `produits-service`
(override with `M1_EUREKA_APP_NAME`). The Spring name stays `m1-product-service`, which is the name of its Config Server file.

## Keycloak realm

The team frontend uses realm `dropflow` (client `dropflow-web`). M1 verifies the token issuer, and its default is now this same realm (`dropflow`).
The realm file `Backend/keycloak/dropflow-realm.json` carries a `supplier1` user (role `SUPPLIER`, claim `supplier_id`) for M1.
The defaults below only need overriding when M1 runs in a container (internal JWKS URL) or against another Keycloak:

```
KEYCLOAK_ISSUER=http://localhost:8180/realms/dropflow
KEYCLOAK_JWKS=http://localhost:8180/realms/dropflow/protocol/openid-connect/certs
```

Roles are read from `realm_access.roles`. M1 accepts `SUPPLIER`, `MERCHANT`, `ADMIN`, `SERVICE`, plus the French aliases
`FOURNISSEUR` and `ECOMMERCANT` (the team frontend uses `FOURNISSEUR`). The team repo has no realm export yet, so this
combination has **not** been tested here.

## Stack differences (no action needed, listed for review)

| | Team repo | M1 |
|---|---|---|
| Spring Boot | 4.2.0 | 3.4.5 |
| Spring Cloud | 2026.0.0 | 2024.0.1 |
| Java | 17 | 21 (also compiles with `-Djava.version=17`) |

M1 is an independent Maven project; it does not share a parent POM with the Gateway.

## Without a Config Server

M1 normally reads `config/m1-product-service.yml` and `config/application-common.yml` from the Config Server (drop both files
there as they are). Until the team Config Server exists, start M1 from the files directly:

```powershell
$env:M1_CONFIG_IMPORT = "file:./config/m1-product-service.yml,file:./config/application-common.yml"
mvn spring-boot:run
```

`docker compose` is not part of this repo yet: M1 needs MongoDB (`mongodb://m1:m1dev@localhost:27017/m1_product_db?authSource=admin`, dev defaults,
override with `M1_MONGO_URI`) and RabbitMQ (user/password `dropflow` in dev).

## API contract

`docs/m1-openapi.json` is the OpenAPI 3.1 export (15 operations). Live: `http://localhost:8081/swagger-ui.html`.

## What was verified

- M1 started from the config files alone, and from a Config Server; both answered with real merchant tokens (200) and without a token (401).
- Team Gateway (built from `develop`) routing `GET /api/products` to M1: 401 without a token, 200 for supplier, merchant and admin tokens.
- 93 automated tests, 0 failures (Testcontainers).
- Not verified: the team frontend against M1, the team Keycloak realm, M2–M7 consumers (the team repo has none yet).
