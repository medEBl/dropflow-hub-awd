# DropFlow sur Kubernetes

Tout le backend dans un cluster : 7 microservices, Gateway, Eureka, Config Server, Keycloak, RabbitMQ et 7 bases.
Kubernetes redémarre seul un programme qui tombe, et peut en lancer plusieurs copies.

Les images viennent de `ghcr.io`, publiées par GitHub Actions après leurs tests ([guide](../../.github/CI-CD.md)) : rien à construire.

## Démarrer

Il faut environ 6 Go de mémoire libre : **arrêter d'abord Docker Compose** (`docker compose --profile monitoring stop`),
les deux utilisent aussi les mêmes ports. Avec Docker Desktop : *Settings → Kubernetes → Enable Kubernetes*. Puis, depuis la racine du dépôt :

```
kubectl apply -k Backend
kubectl -n dropflow get pods -w
```

Tout est prêt quand chaque ligne affiche `1/1 Running` (quelques minutes la première fois, le temps de télécharger les images).

| Adresse | |
|---|---|
| http://localhost:8080/swagger-ui.html | la Gateway et l'API des 7 microservices |
| http://localhost:8180 | Keycloak |
| http://localhost:3000 | le site, lancé comme d'habitude (`npm run dev` dans `Frontend`) |
| http://localhost:8761 | Eureka, après `kubectl -n dropflow port-forward svc/eureka-server 8761` |

Les bases sont vides au départ, séparées de celles de Docker Compose. Données d'exemple : `node Backend/demo-data/seed.mjs`.

Si `localhost:8080` ne répond pas (cluster sans *LoadBalancer*, comme kind), ouvrir les deux portes à la main :
`kubectl -n dropflow port-forward svc/api-gateway 8080` et `kubectl -n dropflow port-forward svc/keycloak 8180`.

## Les fichiers

| Fichier | Contenu |
|---|---|
| `../kustomization.yaml` | la liste de tout, les réglages communs (ConfigMap) et les mots de passe (Secret) |
| `spring-common.yaml` | ce que les 10 programmes Spring ont en commun : attente, contrôles de santé, mémoire |
| `m1-…yaml` à `m7-…yaml` | un fichier par microservice : son image, son port, sa base |
| `api-gateway.yaml`, `eureka-server.yaml`, `config-server.yaml` | l'infrastructure Spring Cloud |
| `databases.yaml`, `rabbitmq.yaml`, `keycloak.yaml` | les bases, les messages, les comptes |

| Mot | En clair |
|---|---|
| **Pod** | un programme qui tourne |
| **Deployment** | garde le bon nombre de pods, les remplace s'ils tombent ou si l'image change |
| **StatefulSet** + **PVC** | pareil pour une base, avec un disque qui survit au redémarrage |
| **Service** | une adresse fixe (`m1-db`, `rabbitmq`…) vers des pods qui changent |
| **ConfigMap** / **Secret** | les réglages / les mots de passe, hors des images |
| **Probes** | Kubernetes demande à chaque service s'il est démarré, prêt et vivant (`/actuator/health/...`) |

## Démonstration (3 minutes)

1. **Réparation automatique** : `kubectl -n dropflow delete pod -l app=echanges-service`, puis `kubectl -n dropflow get pods`.
   Un nouveau pod M6 apparaît aussitôt, sans rien faire, et répond après 20 à 30 secondes.
2. **Plusieurs copies** : `kubectl -n dropflow scale deployment m2-integration-service --replicas=2`.
   Eureka affiche deux M2, et la Gateway partage les requêtes entre eux environ 10 secondes après qu'ils sont prêts.
3. **Mise à jour sans coupure** : `kubectl -n dropflow rollout restart deployment m2-integration-service`.
   L'ancien M2 ne s'arrête que lorsque le nouveau est prêt. Avec deux copies, on peut naviguer dans le site pendant ce temps :
   si une copie vient de s'arrêter, la Gateway pose la question à l'autre (lectures seulement).
   Revenir à une copie : `kubectl -n dropflow scale deployment m2-integration-service --replicas=1`.

M7 reste toujours à une seule copie : il garde en mémoire les utilisateurs connectés aux notifications.

## Vérifier tout le projet

Avec le `port-forward` d'Eureka ouvert, dans Git Bash : `SUPERVISION=non bash .github/scripts/smoke-test.sh`

## Un problème ?

```
kubectl -n dropflow get pods
kubectl -n dropflow describe pod <nom>
kubectl -n dropflow logs <nom>
```

`Init:0/1` : le pod attend un autre programme. `kubectl -n dropflow logs <nom> -c wait` dit lequel.

## Arrêter

`kubectl delete -k Backend` enlève tout, **données comprises**. Celles de Docker Compose ne sont pas touchées.
