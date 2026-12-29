# Tests et livraison automatiques (GitHub Actions)

À chaque push sur `develop` ou `main`, et pour chaque pull request, GitHub fait seul ce travail sur ses propres machines.
Résultats : onglet **Actions** du dépôt. Pour lancer à la main : Actions → *DropFlow CI/CD* → *Run workflow*.

```
Tests de 8 projets Java ─┐
                         ├─→ Projet complet : construire, démarrer, vérifier ─→ Publier les 10 images
Site : types, tests ─────┘
```

| Étape | Ce qu'elle fait |
|---|---|
| **Tests** | tests de M2, M3, M5, M6, M7, Gateway, Eureka et Config Server, en même temps ; vrais PostgreSQL, MongoDB et RabbitMQ pour ceux qui en ont besoin |
| **Site** | types, tests et construction du site |
| **Projet complet** | construit les images, démarre tout avec `docker compose`, puis lance `scripts/smoke-test.sh` |
| **Publier** | envoie sur `ghcr.io` les images qui viennent d'être vérifiées (`develop` et `main` seulement) |

Une étape ne commence que si les précédentes ont réussi : une image cassée n'est jamais publiée.
M1 et M4 lancent leurs tests dans leur propre workflow (`m1-ci.yml`, `m4-ci.yml`), quand leur dossier change.

## Ce que vérifie `smoke-test.sh`

- Eureka connaît les 7 microservices, la Gateway et le Config Server.
- Keycloak connecte les comptes de test.
- Chaque microservice, à travers la Gateway : refuse sans connexion (401), répond à un administrateur (200), donne sa documentation.
- Un fournisseur ne peut pas lire les commandes (403).
- Prometheus reçoit les chiffres des 11 programmes et Grafana répond.

Il ne modifie rien. Sur son PC, projet démarré avec la supervision, dans Git Bash :

```
bash .github/scripts/smoke-test.sh
```

## Images publiées

`ghcr.io/<compte>/<dépôt>/<service>:develop` (ou `:main`), et la même avec le numéro du commit, pour revenir à une version précise.
Le mot de passe de publication est créé par GitHub pour chaque exécution : aucun secret n'est écrit dans le dépôt.

## Si c'est rouge

Actions → l'exécution → l'étape en rouge. Pour des tests, le détail est aussi dans *Artifacts* en bas de la page.
Si la même étape passe en la relançant (*Re-run failed jobs*), c'était le réseau.
