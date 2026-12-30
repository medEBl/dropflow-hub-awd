# DropFlow Hub

[![DropFlow CI/CD](https://github.com/medEBl/dropflow-hub-awd/actions/workflows/ci-cd.yml/badge.svg?branch=develop)](https://github.com/medEBl/dropflow-hub-awd/actions/workflows/ci-cd.yml)

Dropshipping platform, confirmation call center & automated logistics fulfillment.
Mini-project AWD, ESPRIT, 2026-2027.

## Team
| Member | Microservice |
|---|---|
| Yasser Chebbi | M1 — Product & Stock (MongoDB) |
| Youssef Jaouani | M2 — Shop Integration (PostgreSQL) |
| Houssaine Bouaziz | M3 — Orders & Call Center (MySQL) |
| Eya Frikha | M4 — Logistics (PostgreSQL) |
| Aziz Arfaoui | M5 — Transactions (PostgreSQL) |
| Mouhamed Ben Lakhel | M6 — Exchanges (MySQL), M7 — Support & Logs (MongoDB) |

## Stack
Java 17 (M1: 21) · Spring Boot 3.4 to 4.2 · Spring Cloud (Eureka, Gateway, Config Server, OpenFeign) · Keycloak · RabbitMQ ·
MySQL / PostgreSQL / MongoDB · Next.js (React) · Docker Compose

## Run
Needs Docker and Node 18+.

```
docker compose up -d --build        # databases, RabbitMQ, Keycloak, Eureka, Config Server, Gateway, 7 microservices
node Backend/demo-data/seed.mjs     # optional, once: example products, orders and parcels
cd Frontend
npm install
npm run dev                         # http://localhost:3000
```

First run: copy `Frontend/.env.example` to `Frontend/.env.local`. Test accounts (password = username): `admin1`, `merchant1`,
`merchant2`, `supplier1`, `agent1`, `logistic1`, `finance1`, `support1`.

Monitoring of every service (Grafana http://localhost:3001, guide: [Backend/monitoring](Backend/monitoring/README.md)):

```
docker compose --profile monitoring up -d
```

Every call goes through the Gateway (http://localhost:8080) with a Keycloak token.

On Kubernetes: `kubectl apply -k Backend` ([guide](Backend/k8s/README.md)).

Online in the cloud (GitHub Codespaces, AWS): `bash Backend/cloud/start.sh` ([guide](Backend/cloud/README.md)).

Every push is tested, started as a whole and published by GitHub Actions: [guide](.github/CI-CD.md).

API documentation of the 7 microservices on one page: http://localhost:8080/swagger-ui.html (choose the service at the top right,
then **Authorize** with a test account).

## Repository structure
- `Backend/` — one project per microservice + infrastructure
- `Frontend/` — Next.js app
- `Documentation/Presentation` — slides
- `Documentation/Diagrams` — architecture / UML
- `Documentation/contracts` — API & event contracts per service

## Ports
| Service | Port |
|---|---|
| API Gateway | 8080 |
| M1 Products (Eureka name `produits-service`) | 8081 |
| M2 Integration | 8082 |
| M3 Orders & Call Center | 8083 |
| M4 Logistics | 8084 |
| M5 Transactions (Eureka name `transactions-service`) | 8085 |
| M6 Exchange | 8086 |
| M7 Support & Logs (Eureka name `support-service`) | 8087 |
| Eureka | 8761 |
| Config Server | 8888 |
| Keycloak | 8180 |
| RabbitMQ | 5672 / 15672 |

## Git workflow
`main` (stable, tagged) ← `develop` (integration) ← `feature/mX-*`, `infra/*`, `fix/*` via Pull Request.
