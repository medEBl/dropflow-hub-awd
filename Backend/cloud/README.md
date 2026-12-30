# DropFlow dans le cloud

Tout le projet en ligne sur une machine louée, avec des adresses publiques : le site, la Gateway, Keycloak, Eureka,
les 7 microservices, RabbitMQ et les 7 bases. Une seule commande, rien à construire : les images viennent de `ghcr.io`,
publiées par GitHub Actions après leurs tests ([guide](../../.github/CI-CD.md)).

## Sur GitHub Codespaces (gratuit, sans carte bancaire)

GitHub prête une machine Linux avec Docker, dans son cloud : 4 processeurs et 16 Go, décrite dans
[`.devcontainer/`](../../.devcontainer/devcontainer.json). Un compte gratuit a 120 heures-processeur par mois, soit **30 heures**
avec 4 processeurs. Au-delà, elle s'arrête : rien n'est facturé sans carte enregistrée.

1. Sur la page du dépôt, choisir la branche `develop`, puis *Code → Codespaces → Create codespace on develop*.
2. Dans le terminal qui s'ouvre : `bash Backend/cloud/start.sh`
3. Si le script le demande, rendre les ports publics : onglet *Ports*, clic droit sur 3000, 8080, 8180 et 8761,
   *Port Visibility → Public*. Il reprend tout seul. S'il reste bloqué alors que tout est public, le lien d'un port est cassé côté
   GitHub (vu une fois sur 8180, erreur 404) : retirer ce port avec la croix, le rajouter avec *Add Port*, puis le rendre public.

À la fin, le terminal affiche les adresses. Au premier passage, GitHub montre une page d'avertissement : cliquer sur *Continue*.

```
== DropFlow est en ligne
Site      https://…-3000.app.github.dev
API       https://…-8080.app.github.dev/swagger-ui.html
Eureka    https://…-8761.app.github.dev
```

Le lancer **avant** de passer devant le professeur, pas devant lui. Les comptes sont ceux du projet (`admin1`, `merchant1`…, mot de
passe = nom) et les données d'exemple sont déjà là. Ces adresses sont publiques : ne les donner qu'aux personnes de la démonstration.

La machine s'endort après 30 minutes sans activité. La rouvrir depuis https://github.com/codespaces et relancer la même commande :
les adresses et les données sont conservées. **Après la démonstration, la supprimer** au même endroit.

## Sur AWS ou une autre machine

Ubuntu avec Docker, 4 Go de mémoire, 20 Go de disque, ports 3000, 8080, 8180 et 8761 ouverts **seulement à son adresse IP**
(les mots de passe sont ceux de la démonstration) :

```
git clone -b develop https://github.com/medEBl/dropflow-hub-awd.git && cd dropflow-hub-awd
sudo PUBLIC_HOST=<adresse IP publique> bash Backend/cloud/start.sh
```

Le script connaît aussi KillerCoda (non testé) : ce site demande maintenant une carte bancaire, même pour ses machines gratuites.

## Ce qui change par rapport au PC

| Sur le PC | Dans le cloud | Pourquoi |
|---|---|---|
| images construites sur place | images de `ghcr.io` | ce sont celles qui ont passé les tests |
| environ 5,5 Go | testé dans une machine de 4 Go | moins de mémoire pour chaque programme, et un fichier d'appoint (*swap*) |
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
