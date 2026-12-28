# M1 — Product & Stock contract

- REST contract (OpenAPI 3.1, 15 operations): [`m1-openapi.json`](m1-openapi.json). Live Swagger UI: `http://localhost:8081/swagger-ui.html`.
- Events (RabbitMQ topic exchange `dropflow.events.topic`, DLX `dropflow.events.dlx`): `STOCK_LOW_ALERT` (M1 → M7), `ORDER_CANCELLED` (M3 → M1). See `Backend/m1-product-service/config/m1-product-service.yml`.
- Names, ports, Keycloak realm, running without a Config Server: [`Backend/m1-product-service/docs/dropflow-hub-compatibility.md`](../../../Backend/m1-product-service/docs/dropflow-hub-compatibility.md).
- Postman collection: `Backend/m1-product-service/postman/`.
