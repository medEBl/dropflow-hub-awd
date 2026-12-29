# Démo du M4 — Logistique & Fulfillment

Durée : **3 à 4 minutes**. Le but est de montrer la séquence 2 de la présentation (slide 19) :
`ORDER_CONFIRMED` → collecte → emballage + bordereau → expédition → livraison → `PARCEL_DELIVERED` vers M5.

Comme M3 et M5 ne sont pas encore développés, on **les simule avec RabbitMQ** :
- on publie nous-mêmes l'événement que M3 enverrait ;
- on crée la file qu'utilisera M5, pour montrer que l'événement y arrive.

Deux parcours, bien séparés :

| | Parcours A — mon PC actuel | Parcours B — Docker complet |
|---|---|---|
| Quand | démo rapide, sans Docker | démo « comme en production », Docker Desktop lancé |
| Base | H2 en mode PostgreSQL (profil `demo`) | PostgreSQL 16 dans un conteneur |
| RabbitMQ | service Windows « RabbitMQ » | conteneur `rabbitmq:3-management` |
| M4 | lancé par IntelliJ | conteneur `eclipse-temurin:17-jre` qui exécute le jar |
| Compilation / tests | IntelliJ (panneau Maven) | IntelliJ (panneau Maven) |

Sur ce PC, `mvn` et `mvnw` **ne sont pas** des commandes PowerShell disponibles : c'est normal, Maven
est fourni par IntelliJ. Docker Desktop est installé : `docker` sert uniquement au parcours B.

Toutes les commandes PowerShell se tapent **depuis le dossier du service**
`C:\ProjetWeb\dropflow-hub-awd\Backend\m4-logistics-service`. Le Terminal d'IntelliJ s'ouvre à la racine du
projet : y faire une seule fois `cd Backend\m4-logistics-service`.

---

## 0. Parcours A — préparer mon PC actuel (sans Docker ni `mvn`)

| Outil | Sur ton PC | Rôle |
|---|---|---|
| IntelliJ IDEA + JDK 17 | `C:\Users\ASUS X1502 I5\.jdks\openjdk-17.0.2` | compiler, tester, lancer Spring Boot |
| RabbitMQ 4.4.1 | service Windows « RabbitMQ » | broker des événements |
| PostgreSQL | **pas installé** → profil `demo` (H2 en mode PostgreSQL) | base `logistics_db` |

> Le profil `demo` change **uniquement** la base de données : H2 sur disque, en mode compatible
> PostgreSQL. Le code, les entités, l'API et RabbitMQ sont exactement les mêmes. Si on te pose la
> question : « en production c'est PostgreSQL (profil par défaut, et parcours B). Pour la démo sur mon
> portable, j'ai activé un profil Spring qui change seulement la DataSource. »

### A.1 Vérifier le dossier courant et RabbitMQ

```powershell
pwd
```
Attendu : `C:\ProjetWeb\dropflow-hub-awd\Backend\m4-logistics-service` ; `ls` montre `mock`, `postman`, `src`, `docker-compose.yml`, `pom.xml`.

```powershell
Get-Service RabbitMQ
```
Attendu : `Status = Running`. S'il est arrêté (PowerShell **administrateur**) :

```powershell
Start-Service RabbitMQ
```

### A.2 Lancer les tests (IntelliJ)

Panneau **Maven** (à droite) → `m4-logistics-service` → **Lifecycle** → double-clic sur **test**.
Attendu : `Tests run: 32, Failures: 0, Errors: 0` puis `BUILD SUCCESS`.

> La ligne `ERROR … Event rejected to dead-letter queue` pendant les tests est **normale** : un test
> envoie volontairement un message invalide.

Si le panneau Maven n'affiche pas le module : clic droit sur `Backend\m4-logistics-service\pom.xml` →
**Add as Maven Project**, puis **Reload All Maven Projects**.

### A.3 Démarrer le service (IntelliJ)

Choisir la configuration **« M4 Logistique (demo) »** puis ▶ (Run). Elle passe l'option
`-Dspring.profiles.active=demo`, qui active la section « demo » à la fin de `application.properties`.

Attendre la ligne `Started LogisticsApplication in ... seconds`. **Garder la console Run visible** : les
logs (« Event published … ») font partie de la démo.

Les avertissements `Connection refused … localhost:8888` sont normaux : le Config Server n'est pas lancé
et son import est `optional`.

```powershell
Invoke-RestMethod http://localhost:8084/actuator/health
```
Attendu : `status = UP`.

### A.4 Simuler M5 et M7 dans RabbitMQ (à faire une seule fois)

```powershell
$r = "http://localhost:15672/api"
curl.exe -u guest:guest -X PUT -H "content-type:application/json" --data-binary "@mock\setup-queue.json" "$r/queues/%2F/dropflow.parcels.delivered"
curl.exe -u guest:guest -X POST -H "content-type:application/json" --data-binary "@mock\setup-binding-m5.json" "$r/bindings/%2F/e/dropflow.events.topic/q/dropflow.parcels.delivered"
curl.exe -u guest:guest -X PUT -H "content-type:application/json" --data-binary "@mock\setup-queue.json" "$r/queues/%2F/demo.m7.journal"
curl.exe -u guest:guest -X POST -H "content-type:application/json" --data-binary "@mock\setup-binding-m7.json" "$r/bindings/%2F/e/dropflow.events.topic/q/demo.m7.journal"
```

> Taper `curl.exe` et non `curl` : dans Windows PowerShell 5.1, `curl` est un alias d'`Invoke-WebRequest`.

- `dropflow.parcels.delivered` ← `shipment.delivered` : la file que **M5** consommera.
- `demo.m7.journal` ← `shipment.#` : joue le rôle du journal **M7** (reçoit tous les événements de M4).

### A.5 Navigateur : ouvrir 3 onglets

| Onglet | URL | Identifiants |
|---|---|---|
| Swagger M4 | http://localhost:8080/api/logistics/swagger-ui/index.html | — |
| Console RabbitMQ | http://localhost:15672 | guest / guest |
| Console H2 (base) | http://localhost:8084/h2-console | JDBC URL : `jdbc:h2:file:~/dropflow-data/logistics_db`, user `sa`, mot de passe vide |

---

## 2. Le déroulé de la démo (commun aux deux parcours)

Dans PowerShell, définir une fois :

```powershell
$api = "http://localhost:8084/api/logistics"
$r = "http://localhost:15672/api"
```

### Étape 1 — Montrer l'API (≈ 20 s)

Onglet **Swagger** : les deux groupes `Pickups` et `Parcels`, les 5 endpoints de la slide 35, les codes
de réponse documentés.

> « M4 expose 5 endpoints pour l'agent logistique. Il ne fait aucun appel synchrone aux autres services :
> tout ce qui vient de M3, M5, M6 passe par RabbitMQ. »

### Étape 2 — Montrer la topologie RabbitMQ (≈ 20 s)

Console RabbitMQ :
- onglet **Exchanges** → `dropflow.events.topic` (type `topic`) ;
- onglet **Queues** → `m4.orders.confirmed`, `m4.exchange.approved` (créées par M4 au
  démarrage, durables) et leurs dead-letter queues `m4.orders.confirmed.dlq`, `m4.exchange.approved.dlq`.

> « Un seul exchange topic pour toute la plateforme ; chaque service possède sa file durable. »

### Étape 3 — M3 confirme une commande (≈ 20 s)

On simule M3 qui publie `ORDER_CONFIRMED` pour la commande 1042 :

```powershell
curl.exe -u guest:guest -X POST -H "content-type:application/json" --data-binary "@mock\publish-order-confirmed.json" "$r/exchanges/%2F/dropflow.events.topic/publish"
```

Réponse attendue : `{"routed":true}`. Dans la **console Run d'IntelliJ**, une ligne `Event published
[shipment.status.updated] … status=TO_COLLECT`. M4 a consommé le message, créé le colis et sa mission de
collecte, **puis** acquitté le message (ACK manuel après l'insertion en base).

Attendre 2 à 3 secondes (le temps que M4 consomme le message), puis :

```powershell
(Invoke-RestMethod "$api/pickups") | Format-Table id, parcelId, orderId, supplierId, status
```

> Les parenthèses autour de `Invoke-RestMethod` sont nécessaires avec Windows PowerShell 5.1 pour que
> la liste JSON soit affichée ligne par ligne.

> « La mission de collecte a été créée automatiquement, sans appel REST. »

### Étape 4 — Collecte chez le fournisseur (≈ 10 s)

```powershell
$p = (Invoke-RestMethod "$api/pickups")[0]
Invoke-RestMethod -Method Put "$api/pickups/$($p.id)/collect" -ContentType "application/json" -Body '{"logisticsAgentId":"agt_log_03"}'
```

Statut : `COLLECTED`.

### Étape 5 — Emballage et bordereau (≈ 20 s), le JSON de la slide 36

```powershell
Invoke-RestMethod -Method Post "$api/parcels/$($p.parcelId)/pack" -ContentType "application/json" -Body '{"logisticsAgentId":"agt_log_03","carrierName":"Aramex Tunisie","packageWeightGrams":450}'
```

Réponse : `trackingNumber = TN-xxxxxx`, `status = PACKED` (201 Created). Afficher le bordereau :

```powershell
Invoke-RestMethod "$api/parcels/$($p.parcelId)/label"
```

### Étape 6 — Remise au transporteur, puis la règle métier (≈ 20 s)

```powershell
Invoke-RestMethod -Method Put "$api/parcels/$($p.parcelId)/ship" | Format-List id, status, trackingNumber, shippedAt
```

Statut : `IN_TRANSIT`. On réessaie d'expédier le même colis :

```powershell
curl.exe -i -X PUT "$api/parcels/$($p.parcelId)/ship"
```

Réponse **`409 Conflict`** : `"Cannot ship parcel 1: status is IN_TRANSIT, expected PACKED"`.

> « On ne peut pas sauter ni répéter une étape physique : les transitions sont codées dans l'entité
> Shipment. C'est le 409 prévu dans le contrat. »

### Étape 7 — Livraison et événement vers M5 (≈ 30 s), le moment clé

```powershell
Invoke-RestMethod -Method Put "$api/parcels/$($p.parcelId)/deliver" | Format-List id, status, codAmount, codCollected, deliveredAt
```

Statut : `DELIVERED`, `codCollected = 129.00`. Dans la **console Run d'IntelliJ** : `Event published
[shipment.delivered] ParcelDeliveredEvent[event=PARCEL_DELIVERED, orderId=1042, …]`.

Console RabbitMQ → **Queues** → `dropflow.parcels.delivered` → section **Get messages** → bouton
**Get Message(s)** : le JSON de la slide 36 s'affiche.

> « M5 n'a pas besoin d'être démarré : le message l'attend dans sa file durable. »

Ouvrir aussi `demo.m7.journal` : il contient un `SHIPMENT_STATUS_UPDATED` pour chaque étape
(TO_COLLECT, COLLECTED, PACKED, IN_TRANSIT, DELIVERED).

### Étape 8 — Résilience (≈ 30 s, si le temps le permet)

**Idempotence**, on renvoie le même `ORDER_CONFIRMED` :

```powershell
curl.exe -u guest:guest -X POST -H "content-type:application/json" --data-binary "@mock\publish-order-confirmed.json" "$r/exchanges/%2F/dropflow.events.topic/publish"
(Invoke-RestMethod "$api/parcels") | Format-Table id, orderId, status
```

Toujours **un seul** colis pour la commande 1042 (log : `ORDER_CONFIRMED already processed`).

**Message invalide → dead-letter queue :**

```powershell
curl.exe -u guest:guest -X POST -H "content-type:application/json" --data-binary "@mock\publish-invalid-event.json" "$r/exchanges/%2F/dropflow.events.topic/publish"
```

Après 2 à 3 secondes, console RabbitMQ → `m4.orders.confirmed.dlq` : 1 message. Il n'a pas été perdu et ne bloque pas la file.

**Échange SAV (M6) :**

```powershell
curl.exe -u guest:guest -X POST -H "content-type:application/json" --data-binary "@mock\publish-exchange-approved.json" "$r/exchanges/%2F/dropflow.events.topic/publish"
(Invoke-RestMethod "$api/parcels") | Format-Table id, orderId, type, exchangeId, sku, quantity, codAmount, status
```

Un colis `EXCHANGE_REPLACEMENT` avec `codAmount = 0`.

### Étape 9 — La base (optionnel, ≈ 15 s)

Console H2 → `SELECT * FROM shipment;` : montrer `tracking_number` et `source_event_key` (`ORDER-1042`,
`EXCHANGE-19`), les deux colonnes UNIQUE.

---

## 2 bis. Parcours B — environnement Docker complet (Docker Desktop installé)

Testé sur ce PC (Docker Desktop 29.5.2, Compose v5.1.4) : les 3 conteneurs démarrent, M4 se connecte à
PostgreSQL, et le scénario complet passe (collecte → `TN-xxxxxx` → 409 sur le 2e `ship` → `DELIVERED` →
`PARCEL_DELIVERED` dans `dropflow.parcels.delivered`, ligne `ORDER-1042` dans la table `shipment`).

Toutes les commandes se tapent depuis `C:\ProjetWeb\dropflow-hub-awd\Backend\m4-logistics-service`.

**B.1 Vérifier Docker** (Docker Desktop lancé, « Engine running ») :
```powershell
docker --version
```
```powershell
docker compose version
```
```powershell
docker info --format "{{.ServerVersion}} {{.OperatingSystem}}"
```
Attendu : `Docker version 29.x`, `Docker Compose version v5.x`, `… Docker Desktop`. Si `docker` n'est pas
reconnu juste après l'installation : fermer et rouvrir PowerShell (ou IntelliJ).

**B.2 Télécharger les images dans Docker** (une seule fois, environ 1,2 Go sur disque) :
```powershell
docker compose pull
```
```powershell
docker images
```
Attendu : `postgres:16-alpine`, `rabbitmq:3-management`, `eclipse-temurin:17-jre`.
(Équivalent image par image : `docker pull postgres:16-alpine`, `docker pull rabbitmq:3-management`,
`docker pull eclipse-temurin:17-jre`.)

**B.3 Construire l'image de M4** (le jar est compilé par Maven dans l'image, rien à faire dans IntelliJ) :
```powershell
docker compose build m4-logistics-service
```

**B.4 Libérer les ports** :
- arrêter le M4 lancé dans IntelliJ (■), qui occupe 8084 ;
- arrêter le service Windows RabbitMQ, qui occupe 5672 / 15672 (PowerShell **administrateur**) :
```powershell
Stop-Service RabbitMQ
```
```powershell
netstat -ano | Select-String ":5672 |:15672 |:8084 |:5432 " | Select-String LISTENING
```
Attendu : aucune ligne.

**B.5 Identifiants, puis démarrer et vérifier** : une seule fois, créer le `.env` (jamais commité) et y remplacer
les deux `change-me-strong-password` par de vrais mots de passe. Pour cette démo sans Keycloak, y mettre aussi
`SECURITY_ENABLED=false` (sinon l'API répond 401 sans token). Sans `POSTGRES_PASSWORD`, `docker compose` refuse
de démarrer. Ne pas lancer PostgreSQL avec le bouton **Run** de Docker Desktop (onglet Images) : ce bouton crée un
conteneur SANS variables, d'où l'erreur `Database is uninitialized and superuser password is not specified`.
```powershell
copy .env.example .env
```
```powershell
docker compose up -d --build
```
```powershell
docker compose ps
```
Attendu : projet `m4-logistics` ; `m4-logistics-db`, `m4-rabbitmq` et `m4-logistics-service` en `Up (healthy)`.
```powershell
docker compose logs -f m4-logistics-service
```
Attendre `Started LogisticsApplication` (≈ 20 s), puis `Ctrl + C` (les conteneurs continuent de tourner).
```powershell
Invoke-RestMethod http://localhost:8084/actuator/health
```
Attendu : `status = UP`, avec `db` = PostgreSQL UP et `rabbit` UP.

**B.6 Dérouler la même démo** : étape A.4 (files M5 / M7), puis étapes 1 à 8 ci-dessus, avec les mêmes
URL. Seule l'étape 9 change, la base étant PostgreSQL :
```powershell
docker exec -it m4-logistics-db psql -U logistics -d logistics_db -c "select id, order_id, status, source_event_key, tracking_number from shipment;"
```

**B.7 Arrêter** :
```powershell
docker compose down
```
(les données restent dans le volume `m4-logistics_logistics-data` ; `docker compose down -v` efface la base). Les images restent dans Docker. Puis, pour revenir au
parcours A (PowerShell administrateur) :
```powershell
Start-Service RabbitMQ
```

**Variante sans arrêter le service Windows RabbitMQ ni IntelliJ** : changer seulement les ports côté Windows
dans le `.env` (`RABBITMQ_AMQP_PORT=5673`, `RABBITMQ_UI_PORT=15673`, `M4_PORT=8094`). Les conteneurs continuent de
se parler sur les ports standards.
```powershell
docker compose up -d
```
Puis utiliser `$api = "http://localhost:8094/api/logistics"` et `$r = "http://localhost:15673/api"`.

**Variante infrastructure seule** : `docker compose up -d logistics-db rabbitmq`, puis M4 lancé depuis
IntelliJ **sans** profil `demo` (Run sur `LogisticsApplication`) : il utilise PostgreSQL sur `localhost:5432`.

---

## 3. Démo de secours avec Swagger (sans terminal)

Si les commandes posent problème, tout se fait aussi dans Swagger (bouton **Try it out**) :

1. Console RabbitMQ → Exchanges → `dropflow.events.topic` → **Publish message** :
   routing key `orders.confirmed`, Properties : `content_type` = `application/json`, Payload :
   `{"event":"ORDER_CONFIRMED","orderId":1042,"merchantId":"merch_42","productId":"prd_901","supplierId":"sup_12","codAmount":129.00}`
   (**sans `content_type`, le message part en dead-letter queue**).
2. Swagger : `GET /api/logistics/pickups` → noter `id` et `parcelId`.
3. `PUT /pickups/{id}/collect` (corps vide accepté).
4. `POST /parcels/{parcelId}/pack` avec `{"logisticsAgentId":"agt_log_03","carrierName":"Aramex Tunisie","packageWeightGrams":450}`.
5. `PUT /parcels/{parcelId}/ship`, puis une deuxième fois pour montrer le 409.
6. `PUT /parcels/{parcelId}/deliver`.

---

## 4. Remettre à zéro entre deux répétitions (parcours A)

1. IntelliJ : carré rouge ■ pour arrêter le service.
2. Supprimer la base de démo :
   ```powershell
   Remove-Item -Recurse -Force "$HOME\dropflow-data"
   ```
3. Vider les files de test :
   ```powershell
   curl.exe -u guest:guest -X DELETE "$r/queues/%2F/dropflow.parcels.delivered/contents"
   curl.exe -u guest:guest -X DELETE "$r/queues/%2F/demo.m7.journal/contents"
   curl.exe -u guest:guest -X DELETE "$r/queues/%2F/m4.orders.confirmed.dlq/contents"
   ```
4. Relancer ▶ « M4 Logistique (demo) » dans IntelliJ. Les identifiants repartent à 1.

---

## 5. Problèmes fréquents

| Symptôme | Cause / solution |
|---|---|
| `ClassNotFoundException` au lancement | Maven pas importé : panneau Maven → Reload All Maven Projects |
| `Port 8084 was already in use` | une ancienne instance tourne encore : ■ dans IntelliJ, ou `docker compose down` |
| `mvn` ou `.\mvnw.cmd` « n'est pas reconnu » | normal sur ce PC : utiliser le panneau Maven d'IntelliJ |
| `docker` « n'est pas reconnu » | rouvrir PowerShell après l'installation ; vérifier que Docker Desktop est lancé |
| `error during connect … dockerDesktopLinuxEngine` | Docker Desktop n'est pas démarré : le lancer, attendre « Engine running » |
| Conteneur M4 : `No spring.config.import property has been defined` | image ancienne : `docker compose up -d --build m4-logistics-service` |
| `docker compose up` : port 5672 already allocated | le service Windows RabbitMQ tourne : `Stop-Service RabbitMQ` (admin) |
| Conteneur M4 qui s'arrête aussitôt | lire la cause : `docker compose logs m4-logistics-service` |
| `Connection refused … 5672` au démarrage | RabbitMQ arrêté : `Start-Service RabbitMQ` (PowerShell admin) |
| `{"routed":false}` à l'étape 3 | le service n'est pas démarré (sa file n'existe pas encore) |
| Pickups vide après publication | le `content_type` manquait → regarder `m4.orders.confirmed.dlq` |
| Base verrouillée dans la console H2 | utiliser exactement `jdbc:h2:file:~/dropflow-data/logistics_db` ; `AUTO_SERVER` autorise les deux accès |
