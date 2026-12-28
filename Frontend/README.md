# DropFlow Hub &bull; Frontend & Authentification Keycloak OIDC

Application Frontend **Next.js 14+ (App Router, TypeScript strict)** pour la plateforme microservices **DropFlow Hub**. L'authentification et l'autorisation sont entièrement déléguées à **Keycloak** via le protocole **OpenID Connect (Authorization Code Flow avec PKCE S256)**.

---

## 1. Démarrage Rapide

### Prérequis
- Docker Desktop en cours d'exécution
- Node.js 18+ (testé sous v26.13) & npm

### Étape 1 : Keycloak (Port 8180, realm `dropflow`)
Keycloak n'est pas encore dans ce dépôt (port réservé : 8180, voir README racine). En attendant, l'espace M2
se démontre sans connexion avec `AUTH_DISABLED=true` (voir « Espace M2 » plus bas).

### Étape 2 : Configurer les variables d'environnement
Le fichier `.env.local` est déjà préconfiguré pour le développement local. Vous pouvez vous baser sur `.env.example` :
```env
AUTH_SECRET=dropflow-auth-secret-change-in-production-32-chars-min
AUTH_TRUST_HOST=true
AUTH_KEYCLOAK_ID=dropflow-web
AUTH_KEYCLOAK_SECRET=dropflow-web-secret-key-2026
AUTH_KEYCLOAK_ISSUER=http://localhost:8180/realms/dropflow
NEXT_PUBLIC_GATEWAY_URL=http://localhost:8080
```

### Étape 3 : Installer les dépendances et lancer l'application
```bash
cd Frontend
npm install
npm run dev
```
Ouvrez [http://localhost:3000](http://localhost:3000) dans votre navigateur.

---

## 2. Configuration Keycloak

Le serveur Keycloak s'exécute sur le port **8180** (`http://localhost:8180`) pour ne pas entrer en conflit avec les autres services du cluster (API Gateway sur le port 8080).

### Paramètres du Realm et Client
- **Realm :** `dropflow`
- **Client :** `dropflow-web`
  - **Type de client :** Confidentiel (`clientAuthenticatorType: client-secret`)
  - **Flux :** Standard Flow (Authorization Code) activé avec PKCE S256
  - **URI de redirection valide :** `http://localhost:3000/api/auth/callback/keycloak`
  - **Origine Web :** `http://localhost:3000`
  - **Post-logout redirect URI :** `http://localhost:3000`

### Emplacements des captures d'écran (Screenshots Placeholders)
Pour le rapport de validation et la documentation projet, voici les captures recommandées de la console Keycloak :

![Configuration du Realm DropFlow](docs/screenshots/keycloak-realm.png)
*Figure 1 : Vue d'ensemble du Realm DropFlow (port 8180).*

![Configuration du Client dropflow-web](docs/screenshots/keycloak-client.png)
*Figure 2 : Paramétrage du client confidentiel dropflow-web et des URIs de redirection.*

![Gestion des Rôles de Realm](docs/screenshots/keycloak-roles.png)
*Figure 3 : Liste des 7 rôles métier DropFlow dans Keycloak.*

![Utilisateurs de test et assignation des rôles](docs/screenshots/keycloak-users.png)
*Figure 4 : Comptes de test préconfigurés avec rôles et identifiants.*

---

## 3. Comptes de Test Préconfigurés

Chaque utilisateur est initialisé avec un mot de passe dev non temporaire et le rôle correspondant inclus dans `realm_access.roles` :

| Rôle | Identifiant | Mot de passe | Périmètre fonctionnel |
| :--- | :--- | :--- | :--- |
| **`ADMIN`** | `admin1` | `admin1` | Accès complet, `/admin`, approbation des échanges |
| **`AGENT`** | `agent1` | `agent1` | Saisie et confirmation des commandes, demandes d'échange |
| **`LOGISTICS`** | `logistic1` | `logistic1` | Clôture des commandes livrées, inspection des retours |
| **`SUPPORT`** | `support1` | `support1` | Suivi des commandes et des demandes d'échange |
| **`MERCHANT`** | `merchant1` | `merchant1` | Produits, boutiques, commandes et échanges de `mrc_007` |
| **`MERCHANT`** | `merchant2` | `merchant2` | Même périmètre pour `mrc_008` |
| **`SUPPLIER`** | `supplier1` | `supplier1` | Catalogue et stock du fournisseur `sup_001` |

---

## 4. Diagramme de Séquence du Flux d'Authentification

```mermaid
sequenceDiagram
    autonumber
    actor User as Navigateur (Client)
    participant Next as Next.js (App Router / Auth.js)
    participant KC as Keycloak (Port 8180)
    participant GW as Spring Cloud API Gateway (Port 8080)
    participant MS as Microservice (ex: Inventory Port 8084)

    User->>Next: GET /dashboard (non authentifié)
    Next-->>User: 307 Redirection vers /login
    User->>Next: Clic sur "Se connecter avec Keycloak"
    Next-->>User: 302 Redirection vers Keycloak (/protocol/openid-connect/auth + PKCE)
    User->>KC: Saisie identifiants (email + mot de passe)
    KC-->>User: 302 Redirection vers /api/auth/callback/keycloak?code=AUTH_CODE
    User->>Next: GET /api/auth/callback/keycloak?code=AUTH_CODE
    Note over Next,KC: Échange sécurisé serveur-à-serveur
    Next->>KC: POST /protocol/openid-connect/token (code + client_secret + pkce_verifier)
    KC-->>Next: Réponse OIDC : Access Token (JWT), Refresh Token, ID Token
    Next->>Next: jwt callback : extraction realm_access.roles & calcul expiration
    Next-->>User: Set-Cookie (Session HTTPOnly chiffrée) + 302 vers /dashboard
    User->>Next: GET /dashboard (avec cookie de session)
    Next-->>User: 200 OK Affichage du profil, badges des rôles et jeton actif
    
    opt Appel API Gateway via lib/api.ts
        Next->>GW: GET /api/inventory/stocks/HOOD-BOXY-BLK-M (Authorization: Bearer <accessToken>)
        GW->>GW: Validation signature JWT (JWKS Keycloak) & extraction roles
        GW->>MS: Routage vers lb://inventory-service (Authorization: Bearer <accessToken>)
        MS->>MS: Validation locale + vérification authority (ROLE_FOURNISSEUR/ADMIN)
        MS-->>GW: 200 OK { sku, available: 37, inStock: true }
        GW-->>Next: 200 OK Réponse JSON
        Next-->>User: Données affichées
    end

    opt Déconnexion globale (RP-Initiated Logout)
        User->>Next: Clic sur "Déconnexion" (/api/auth/logout)
        Next->>Next: Destruction session locale NextAuth
        Next-->>User: 307 vers Keycloak /protocol/openid-connect/logout
        User->>KC: Révocation session SSO Keycloak
        KC-->>User: Redirection post-logout vers /login
    end
```

---

## 5. Architecture Côté Frontend

1. **`auth.ts` :** Configuration d'Auth.js v5 avec le fournisseur Keycloak :
   - `jwt` callback : extrait `accessToken`, `refreshToken`, `expiresAt`, et parse les rôles depuis `realm_access.roles` du payload JWT.
   - **Rafraîchissement automatique :** Dès que le jeton arrive à expiration (avec marge de sécurité de 10s), une requête POST vers le `token_endpoint` de Keycloak avec `grant_type: refresh_token` renouvelle le jeton de manière transparente sans déconnecter l'utilisateur.
   - `session` callback : expose `session.roles`, `session.user.id`, `session.user.username` et `session.error`. Le jeton d'accès n'est jamais envoyé au navigateur : les relais `/api/mX` le lisent côté serveur via `lib/server/keycloak-session.ts`.
2. **`middleware.ts` :** Intercepte chaque requête vers les routes applicatives :
   - Redirige les utilisateurs non authentifiés vers `/login`.
   - Redirige les utilisateurs déjà authentifiés depuis `/login` vers `/dashboard`.
   - Applique le **RBAC** : la route `/admin` est strictement réservée au rôle `ADMIN`. Un utilisateur sans ce rôle est dirigé vers `/unauthorized?required=ADMIN`.
3. **`types/next-auth.d.ts` :** Augmentation des types TypeScript pour `Session` et `JWT`.
4. **`app/api/auth/logout/route.ts` :** Gestion de la fin de session Keycloak OIDC (RP-Initiated Logout).
5. **`lib/api.ts` :** Helper `apiFetch` injectant systématiquement `Authorization: Bearer <accessToken>` pour tous les appels vers la Gateway.

---

## 6. Note d'Intégration Backend (Spring Cloud & Microservices)

> **Note :** Cette section est documentaire conformément aux consignes du projet.

Pour que la **Spring Cloud Gateway** et chaque microservice (ex: `user-service`, `inventory-service`, `order-service`) valident le jeton émis par Keycloak :

### Dépendance Maven (dans chaque `pom.xml`)
```xml
<dependency>
    <groupId>org.springframework.boot</groupId>
    <artifactId>spring-boot-starter-oauth2-resource-server</artifactId>
</dependency>
```

### Configuration Spring Cloud (`application.yml` ou Config Server)
```yaml
spring:
  security:
    oauth2:
      resourceserver:
        jwt:
          issuer-uri: http://localhost:8180/realms/dropflow
          jwk-set-uri: http://localhost:8180/realms/dropflow/protocol/openid-connect/certs
```

### Convertisseur de Rôles Keycloak vers Spring Authorities (`SecurityConfig.java`)
Keycloak place les rôles dans le claim `realm_access.roles`. Par défaut, Spring Security recherche le claim `scope` ou `scp`. Il convient d'enregistrer un `JwtAuthenticationConverter` personnalisé :

```java
@Configuration
@EnableWebSecurity
@EnableMethodSecurity(prePostEnabled = true)
public class SecurityConfig {

    @Bean
    public SecurityFilterChain securityFilterChain(HttpSecurity http) throws Exception {
        http
            .csrf(csrf -> csrf.disable())
            .authorizeHttpRequests(auth -> auth
                .requestMatchers("/actuator/**", "/public/**").permitAll()
                .requestMatchers("/api/admin/**").hasRole("ADMIN")
                .requestMatchers("/api/inventory/**").hasAnyRole("ADMIN", "FOURNISSEUR", "AGENT_LOGISTIQUE")
                .anyRequest().authenticated()
            )
            .oauth2ResourceServer(oauth2 -> oauth2
                .jwt(jwt -> jwt.jwtAuthenticationConverter(jwtAuthenticationConverter()))
            );
        return http.build();
    }

    @Bean
    public JwtAuthenticationConverter jwtAuthenticationConverter() {
        JwtAuthenticationConverter converter = new JwtAuthenticationConverter();
        converter.setJwtGrantedAuthoritiesConverter(jwt -> {
            Map<String, Object> realmAccess = jwt.getClaim("realm_access");
            if (realmAccess == null || !realmAccess.containsKey("roles")) {
                return Collections.emptyList();
            }
            @SuppressWarnings("unchecked")
            List<String> roles = (List<String>) realmAccess.get("roles");
            return roles.stream()
                .map(role -> new SimpleGrantedAuthority("ROLE_" + role))
                .collect(Collectors.toList());
        });
        return converter;
    }
}
```

---

## 7. Sécurité & Bonnes Pratiques

- **Aucun secret dans le code :** Les identifiants sensibles (`AUTH_SECRET`, `AUTH_KEYCLOAK_SECRET`) sont stockés dans `.env.local` et exclus de git via `.gitignore`.
- **Jamais de token dans les URLs ou logs :** L'Authorization Code Flow utilise un échange serveur-à-serveur pour les jetons. Le token est stocké dans un cookie chiffré (`HTTPOnly`, `SameSite=Lax`).
- **Protection PKCE S256 :** Empêche toute interception du code d'autorisation par un tiers.


---

## Espace M2 — Intégrations boutiques (`/integrations`)

Écrans de l'Integration Service (M2) : boutiques connectées, commandes reçues par webhook, journal, testeur de webhook
signé (HMAC-SHA256 calculé dans le navigateur). Le navigateur n'appelle jamais la Gateway directement : la route
`app/api/m2/[...path]` relaie `/api/integrations/**` et `/api/webhooks/**` vers `GATEWAY_URL` en ajoutant le jeton Keycloak.

Démonstration locale sans Keycloak (backend M2 lancé avec `Backend/m2-integration-service/demo/start-local.sh`) :

```bash
cd Frontend
npm install
AUTH_SECRET=dev-only-secret-0123456789abcdef AUTH_DISABLED=true GATEWAY_URL=http://localhost:8080 npm run dev
# http://localhost:3000/integrations
```

`AUTH_DISABLED=true` ne doit jamais être utilisé hors d'un poste de développement.

---

## Espace M6 — Échanges & SAV (`/exchanges`)

Écrans de l'echanges-service (M6) : liste des demandes avec compteurs par statut, création d'une demande, fiche d'une
demande avec son cycle de vie (demande → inspection → décision) et **l'action permise au rôle connecté** :

| Rôle (realm `dropflow`) | Ce qu'il voit / fait |
| :--- | :--- |
| `AGENT`, `SUPPORT`, `MERCHANT` | ouvrir une demande, l'annuler avant inspection (un marchand ne voit que ses demandes) |
| `LOGISTICS` | inspecter le retour (état de l'article, remise en stock si intact) |
| `ADMIN` | tout, dont approuver / refuser |

La route `app/api/m6/[...path]` relaie `/api/exchanges/**` vers la Gateway en ajoutant le jeton Keycloak, ou vers M6 en
direct avec `M6_API_URL=http://localhost:8086` (démonstration sans Eureka ni Gateway).

Démonstration locale (Keycloak de l'équipe, M6 lancé sur 8086) :

```bash
# à la racine du dépôt : RabbitMQ + Keycloak (client dropflow-web, utilisateurs admin1, agent1, logistic1, merchant1…)
docker compose --profile infra up -d
cd Frontend
npm install
npm run dev          # .env.local : variables de .env.example + M6_API_URL=http://localhost:8086
# http://localhost:3000/exchanges  — se connecter avec agent1 / agent1, logistic1 / logistic1, admin1 / admin1
```

Contrat de l'API : `Documentation/contracts/m6.md`.

---

## Espace M7 — Conseil marketing (`/support`) & Journal des événements (`/events`)

Écrans du support-service (M7) : les marchands demandent conseil sur une publicité, le support répond ; l'administrateur
voit tous les événements que M1 à M6 publient sur RabbitMQ, avec un compteur par microservice et l'histoire d'une commande.

| Rôle (realm `dropflow`) | Ce qu'il voit / fait |
| :--- | :--- |
| `MERCHANT` | ouvrir un ticket, lire les réponses, le fermer (uniquement **ses** tickets) |
| `SUPPORT` | voir tous les tickets, répondre, fermer |
| `ADMIN` | tout, dont le journal `/events` |

La route `app/api/m7/[...path]` relaie `/api/support/**` et `/api/events/**` vers la Gateway en ajoutant le jeton Keycloak,
ou vers M7 en direct avec `M7_API_URL=http://localhost:8087`. Fichiers : `lib/m7.ts`, `app/support/**`, `app/events/**`,
`components/m7/**`. Contrat de l'API : `Documentation/contracts/m7.md`.

## Espace M1 — Produits & Stock (`/products`)

Écrans du m1-product-service (M1) : catalogue fournisseurs avec prix de gros, stock par variante (SKU), réservation de
stock pour les marchands et journal des mouvements. Chaque écran n'affiche que ce que **le rôle connecté** a le droit de
faire, comme le fait l'API (la sécurité reste côté M1, jamais désactivée) :

| Rôle (realm `dropflow`) | Ce qu'il voit / fait |
| :--- | :--- |
| `SUPPLIER` | publier un produit (brouillon ou actif), modifier, archiver, ajouter / modifier une variante, réapprovisionner, corriger l'inventaire, voir le stock physique et réservé et le journal des mouvements — sur **ses** produits |
| `MERCHANT` | parcourir les produits actifs (stock disponible uniquement), réserver du stock, consulter et annuler **ses** réservations |
| `ADMIN` | tout, sur tous les produits |

Chaque produit peut porter une **image** : un lien `http(s)` facultatif (`imageUrl`, 2000 caractères au plus) que le fournisseur
saisit à la publication ou à la modification (aperçu immédiat ; champ vidé = image retirée). M1 ne stocke aucun fichier. La
miniature s'affiche dans le catalogue et la photo sur la fiche ; sans lien, ou si l'image ne charge pas, une pastille neutre la remplace.

Les autres rôles sont renvoyés vers la page « Accès refusé » (RBAC dans `middleware.ts`). La déduction de stock
(`/deduct`) est réservée à M3 (rôle `SERVICE`) : elle n'a volontairement pas d'écran.

Fichiers : `lib/m1.ts` (client typé), `app/api/m1/[...path]/route.ts` (relais qui ajoute le jeton Keycloak, limité à
`/api/products/**`), `app/products/**` (pages), `components/m1/**` (catalogue, fiche produit, boîtes de dialogue).
Le relais vise la Gateway (`/api/products/**` → `produits-service`) ou M1 en direct avec `M1_API_URL=http://localhost:8081`.
Contrairement à M2 et M6, M1 n'a **pas** de mode `AUTH_DISABLED` : son API exige toujours un jeton Keycloak.

Démonstration locale (Keycloak de l'équipe, M1 lancé sur 8081) :

```bash
# à la racine du dépôt : RabbitMQ + Keycloak + MongoDB de M1
docker compose --profile infra up -d
# M1 : voir Backend/m1-product-service/README.md (KEYCLOAK_ISSUER=http://localhost:8180/realms/dropflow)
cd Frontend
npm install
npm run dev          # .env.local : variables de .env.example + M1_API_URL=http://localhost:8081
# http://localhost:3000/products  — se connecter avec supplier1 / supplier1, merchant1 / merchant1, admin1 / admin1
```

Contrat de l'API : `Documentation/contracts/m1-product-stock/`.
