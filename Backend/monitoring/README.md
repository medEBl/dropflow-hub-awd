# Supervision de M1 (Prometheus + Grafana)

```bash
docker compose --profile all --profile monitoring up -d --build
```

| Outil | Adresse |
|---|---|
| Prometheus (cible `m1-product-service` : *UP*) | http://localhost:9090/targets |
| Grafana (`admin` / `admin`, à changer hors développement) | http://localhost:3001/d/m1-products |

M1 expose ses métriques sur le port interne 9081 (`M1_METRICS_PORT`), qui n'est pas publié sur la machine.

## Documentation de l'API via la Gateway

http://localhost:8080/produits-service/docs.html (contrat brut : `/produits-service/v3/api-docs`).
