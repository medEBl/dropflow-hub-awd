# DropFlow dans le cloud

Tout le projet en ligne sur une machine louée, avec des adresses publiques : le site, la Gateway, Keycloak, Eureka,
les 7 microservices, RabbitMQ et les 7 bases. Une seule commande, rien à construire : les images viennent de `ghcr.io`,
publiées par GitHub Actions après leurs tests ([guide](../../.github/CI-CD.md)).

## Sur KillerCoda (gratuit)

KillerCoda prête une machine Linux avec Docker pendant **une heure**, puis l'efface. Il faut celle de **4 Go**.

**Préparer, une seule fois** ([aide de KillerCoda](https://killercoda.com/creators/get-started)) :

1. Se connecter sur https://killercoda.com, puis ouvrir *Creator → Repository*.
2. Ajouter le dépôt `medEBl/dropflow-hub-awd`, branche `develop`.
3. Copier la *Deploy Key* de KillerCoda dans GitHub : *Settings → Deploy keys* (lecture seule). Le propriétaire du dépôt doit le faire.
4. *Creator → Scenarios* : « DropFlow Hub dans le cloud » apparaît. Il vient du dossier [`killercoda/`](../../killercoda).

**Mettre en ligne** : ouvrir le scénario et cliquer sur la commande. Compter **environ 10 minutes** de démarrage, plus le
téléchargement des images : la lancer avant de passer devant le professeur, pas devant lui. À la fin, le terminal affiche les adresses :

```
== DropFlow est en ligne
Site      https://…-3000.….killercoda.com
API       https://…-8080.….killercoda.com/swagger-ui.html
Eureka    https://…-8761.….killercoda.com
```

Les comptes sont ceux du projet (`admin1`, `merchant1`…, mot de passe = nom) et les données d'exemple sont déjà là.
Ces adresses sont publiques : ne les donner qu'aux personnes de la démonstration.

## Sur AWS ou une autre machine

Ubuntu avec Docker, 4 Go de mémoire, 20 Go de disque, ports 3000, 8080, 8180 et 8761 ouverts **seulement à son adresse IP**
(les mots de passe sont ceux de la démonstration) :

```
git clone -b develop https://github.com/medEBl/dropflow-hub-awd.git && cd dropflow-hub-awd
sudo PUBLIC_HOST=<adresse IP publique> bash Backend/cloud/start.sh
```

## Ce qui change par rapport au PC

| Sur le PC | Dans le cloud | Pourquoi |
|---|---|---|
| images construites sur place | images de `ghcr.io` | ce sont celles qui ont passé les tests |
| environ 5,5 Go | tient dans une machine de 4 Go | moins de mémoire pour chaque programme, et un fichier d'appoint (*swap*) |
| toutes les bases ouvertes | site, Gateway, Keycloak et Eureka seulement | une base ne doit pas être joignable depuis Internet |
| `localhost` | adresses HTTPS publiques | Keycloak et les services doivent connaître la même adresse, sinon le jeton est refusé |
| site avec `npm run dev` | site dans Docker | version de production, plus légère |

| Fichier | Rôle |
|---|---|
| `start.sh` | prépare la machine, trouve les adresses, démarre par petits groupes, vérifie, ajoute les données |
| `docker-compose.cloud.yml` | les différences avec `docker-compose.yml` |
| `.generated/` | fabriqué par `start.sh` (adresses, secret du site), jamais envoyé sur Git |

## Un problème ?

Relancer `start.sh` ne casse rien. Pour regarder un service :

```
source Backend/cloud/.generated/env
docker compose ps
docker compose logs --tail 50 m4-logistics-service
```
