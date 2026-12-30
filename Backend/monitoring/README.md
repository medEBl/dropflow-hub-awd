# Supervision de DropFlow (Prometheus + Grafana)

Qui marche, qui est lent, qui est en panne : les 7 microservices, la Gateway, Eureka, le Config Server et RabbitMQ.

```
docker compose --profile monitoring up -d --build
```

| Outil | Adresse |
|---|---|
| Grafana (`admin` / `admin`, à changer hors développement) | http://localhost:3001 |
| Alertes | http://localhost:9090/alerts |
| Programmes surveillés (tous *UP*) | http://localhost:9090/targets |

## Comment ça marche

1. Chaque service compte ses requêtes, ses erreurs, ses temps de réponse et sa mémoire (Spring Boot Actuator + Micrometer)
   et les donne sur `/actuator/prometheus`.
2. **Prometheus** lit ces pages toutes les 10 secondes, garde l'historique et vérifie les règles d'alerte.
3. **Grafana** dessine les courbes.

| Tableau de bord | Contenu |
|---|---|
| **Vue d'ensemble** (page d'accueil) | état de chaque service, alertes, requêtes, erreurs, temps de réponse, mémoire, files RabbitMQ, disjoncteurs |
| **Détail d'un service** | un service au choix (liste en haut) : ses adresses, ses codes de réponse, ses erreurs |
| **M1 - Produits et Stock** | les chiffres de M1 |
| **M5 - Finance** | l'argent : ventes, commission, soldes, demandes de retrait, comptes justes ou non |

Un tableau vide juste après le démarrage est normal : attendre une minute et ouvrir quelques pages du site.

## Alertes (`alerts.yml`)

| Alerte | Quand |
|---|---|
| `ServiceArrete` | un service ne répond plus depuis 30 s |
| `TropDErreurs` | plus de 5 % des requêtes d'un service échouent (5xx) |
| `ReponsesLentes` | 5 % des requêtes prennent plus de 2 s, pendant 2 min |
| `DisjoncteurOuvert` | un service a arrêté d'en appeler un autre, qui ne répond pas |
| `MessagesEnEchec` | un message RabbitMQ n'a pas pu être traité (file `.dlq`) |
| `MemoirePresquePleine` | plus de 90 % de la mémoire Java, pendant 5 min |

Alertes de la finance (`finance-alerts.yml`) :

| Alerte | Quand |
|---|---|
| `ComptesFaux` | débits et crédits différents, ou un solde qui ne correspond pas au journal |
| `RetraitsADecider` | 3 demandes de retrait ou plus attendent une décision |
| `RetraitTropAncien` | une demande attend depuis plus de 48 heures |
| `FinanceSansChiffres` | M5 répond mais ne lit plus sa base depuis 1 min |

## Démonstration (2 minutes)

1. Ouvrir la **Vue d'ensemble** : tout est vert.
2. `docker compose stop echanges-service` : au bout de 10 s environ « M6 Échanges » passe au rouge, puis l'alerte `ServiceArrete`
   apparaît. Les autres services continuent.
3. `docker compose start echanges-service` : tout redevient vert et l'alerte disparaît.

## Finance (M5)

Les autres tableaux surveillent les programmes ; celui-ci surveille **l'argent**. Un service peut répondre vite, sans erreur, et se
tromper dans les comptes : c'est ce que `ComptesFaux` détecte.

1. `FinanceMetrics` (M5) lit les totaux dans PostgreSQL toutes les 10 secondes, en arrière-plan.
2. Il les donne à Prometheus sous des noms qui commencent par `dropflow_finance_`.
3. Grafana les affiche, Prometheus vérifie les alertes.

| Contrôle | Ce qu'il vérifie |
|---|---|
| `ledger` | pour chaque commande et chaque retrait, le total des débits est égal au total des crédits |
| `balances` | solde d'un marchand = ce que le journal lui doit, moins ses demandes en attente (l'argent est réservé dès la demande) |

Base arrêtée : les chiffres disparaissent, pour ne jamais montrer un ancien montant comme s'il était actuel.

**Démonstration (2 minutes)** :
1. Ouvrir **M5 - Finance** : les comptes sont justes.
2. Sur le site, avec `merchant2`, faire des demandes de retrait jusqu'à en avoir 3 à décider. Le montant et la courbe changent en
   20 secondes environ, puis `RetraitsADecider` apparaît (compter une minute).
3. Avec `finance1`, accepter une demande : elle passe dans « Acceptés » et l'alerte disparaît.

## Sécurité

`/actuator/prometheus` se lit sans jeton, car Prometheus n'a pas de compte. La page ne contient que des chiffres techniques,
aucune donnée client. La Gateway répond 404 sur `/<service>/actuator/**`, et ses propres chiffres sont sur le port 9080,
non publié sur la machine. M1 fait pareil avec le port 9081 (`M1_METRICS_PORT`),
et M5 avec le port 9085, car ses totaux sont confidentiels : aucun nom de marchand ni de compte n'y figure.

## Ajouter un service

1. `micrometer-registry-prometheus` dans son `pom.xml`, `prometheus` dans `management.endpoints.web.exposure.include`,
   `/actuator/prometheus` dans les adresses publiques de son `SecurityConfig`.
2. Une cible avec son nom (`service`) dans `prometheus.yml`. Les tableaux de bord et les alertes le prennent en compte seuls.
