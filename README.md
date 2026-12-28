# DropFlow Hub

Dropshipping platform, confirmation call center & automated logistics fulfillment.
Mini-project AWD, ESPRIT, 2026-2027.

## Team
| Member | Microservice |
|---|---|
| Eya Frikha | TBD |
| Yasser Chebbi | M1 — Product & Stock (MongoDB, RabbitMQ) |
| Youssef Jaouani | M2 — Integration Service (PostgreSQL) |
| Mouhamed Ben Lakhel | M6 — Support & Exchange (MySQL) |
| Houssaine Bouaziz | M4 - orders |
| Aziz Arfaoui | TBD |

## Stack
Java 17 · Spring Boot 3.5.x · Spring Cloud 2025.0.x · Eureka · Spring Cloud Gateway · Config Server · Keycloak · RabbitMQ · MySQL / PostgreSQL / MongoDB · React · Docker Compose

## Repository structure
- `Backend/` — one project per microservice + infrastructure
- `Frontend/` — React app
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
| M5 Transactions | 8084 |
| M6 Exchange | 8086 |
| M7 Support & Logs (Eureka name `support-service`) | 8087 |
| Eureka | 8761 |
| Config Server | 8888 |
| Keycloak | 8180 |
| RabbitMQ | 5672 / 15672 |

M5 uses port 8084 as requested; the legacy M4 entry above also lists 8084. M4 is not currently part of the root Compose stack, so the team must resolve that port allocation before running both services together.

## Git workflow
`main` (stable, tagged) ← `develop` (integration) ← `feature/mX-*`, `infra/*`, `fix/*` via Pull Request.
