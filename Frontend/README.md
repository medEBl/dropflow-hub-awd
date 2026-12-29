# DropFlow &bull; Le site

Site de DropFlow : accueil public, inscription, et espace connecté pour les vendeurs, les fournisseurs et l'équipe.
**Next.js 15 (App Router, TypeScript strict)**, Tailwind CSS, GSAP. Connexion par **Keycloak** (OpenID Connect, code flow + PKCE).

---

## 1. Démarrage rapide

Il faut Docker Desktop et Node.js 20 ou plus.

```bash
# à la racine du dépôt : bases, RabbitMQ, Keycloak et les services
docker compose up -d
cd Frontend
cp .env.example .env.local     # la première fois seulement
npm install
npm run dev                    # http://localhost:3000
```

Après une modification de `Backend/keycloak/` (réglages ou page de connexion), recréer Keycloak :
`docker compose up -d --force-recreate keycloak`. Il n'a pas de volume : les comptes créés sur le site sont
alors effacés, seuls ceux de `dropflow-realm.json` reviennent.

| Commande | Rôle |
| :--- | :--- |
| `npm run dev` | site de développement |
| `npm run build` puis `npm start` | site de production |
| `npm test` | tests de la connexion et des livraisons |
| `npx tsc --noEmit` | vérification des types |

## 2. Un seul thème

Toutes les pages utilisent `app/theme.css` : couleurs, polices, boutons, cartes, tableaux, graphiques. Le mode clair change
seulement les variables du début du fichier (`[data-theme="light"]`). Les polices (Bricolage Grotesque, Manrope) sont dans `app/fonts/`.

| Dossier | Contenu |
| :--- | :--- |
| `app/` | pages ; `app/(app)/` est l'espace connecté (menu et barre communs) |
| `components/ui/` | éléments communs : boutons, fenêtres, statuts, graphiques, animations |
| `components/shell/` | menu, barre du haut, thème, animation d'arrivée et de départ |
| `components/welcome/` | accueil, connexion, inscription |
| `components/dashboard/`, `components/account/` | tableau de bord, utilisateurs, paramètres |
| `components/m1` à `m7`, `lib/m1.ts` à `lib/m7.ts` | écrans et appels de chaque service |
| `lib/http.ts` | appels et messages d'erreur en mots simples |

La page de connexion est servie par Keycloak : son thème est dans `Backend/keycloak/themes/dropflow/`. Une couleur changée dans
`theme.css` se recopie dans `login/resources/css/login.css`.

## 3. Comptes

Un vendeur ou un fournisseur s'inscrit sur `/register` : le site crée son compte avec son numéro (`mrc_…` ou `sup_…`).
L'administrateur ajoute l'équipe et suspend un compte dans `/admin`. Le site utilise pour cela le compte de service du client
`dropflow-web` (rôles `manage-users`, `view-users`, `query-users`, `view-realm`), uniquement côté serveur (`lib/server/accounts.ts`).

Comptes de développement (mot de passe = identifiant), à retirer avant une mise en production :

| Identifiant | Compte | Ce qu'il fait |
| :--- | :--- | :--- |
| `admin1` | Administrateur | tout, dont les utilisateurs, l'activité et la validation des échanges |
| `agent1` | Agent de confirmation | appels, commandes, demandes d'échange |
| `logistic1` | Logistique | collecte, emballage, livraison, contrôle des retours |
| `support1` | Conseiller | réponses aux vendeurs, suivi des commandes |
| `finance1` | Finance | virements, commission, rapport |
| `merchant1`, `merchant2` | Vendeurs (`mrc_007`, `mrc_008`) | produits, boutiques, commandes, portefeuille |
| `supplier1` | Fournisseur (`sup_001`) | catalogue, stock, gains |

## 4. Connexion

1. `/login` ouvre la page de connexion de Keycloak (`/api/auth/reconnect`), puis revient sur la page demandée.
2. `auth.ts` garde les jetons dans un cookie chiffré `HttpOnly` et les renouvelle tout seul. Ils ne sont jamais envoyés au navigateur.
3. `middleware.ts` renvoie un visiteur non connecté vers `/login`, et un compte qui n'a pas accès à une page vers `/unauthorized`.
4. Les relais `app/api/m1` à `m7` ajoutent le jeton côté serveur avant d'appeler la Gateway ; chaque service revérifie les droits.
5. `/api/auth/logout` ferme la session du site et celle de Keycloak.

Les secrets (`AUTH_SECRET`, `AUTH_KEYCLOAK_SECRET`) sont dans `.env.local`, jamais dans git. Il n'y a pas de « mot de passe
oublié » : il faudrait un serveur d'e-mails.

---

## 5. Note d'Intégration Backend (Spring Cloud & Microservices)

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

## Espace M2 — Intégrations boutiques (`/integrations`)

Écrans de l'Integration Service (M2) : boutiques connectées, commandes reçues par webhook, historique, commande d'essai
signée (HMAC-SHA256 calculé dans le navigateur). Le navigateur n'appelle jamais la Gateway directement : la route
`app/api/m2/[...path]` relaie `/api/integrations/**` et `/api/webhooks/**` vers `GATEWAY_URL` en ajoutant le jeton Keycloak.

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
docker compose up -d rabbitmq keycloak m1-db m2-db m3-db m4-db m5-db m6-db m7-db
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
ou vers M7 en direct avec `M7_API_URL=http://localhost:8087`. Fichiers : `lib/m7.ts`, `app/(app)/support/**`, `app/(app)/events/**`,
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
`/api/products/**`), `app/(app)/products/**` (pages), `components/m1/**` (catalogue, fiche produit, boîtes de dialogue).
Le relais vise la Gateway (`/api/products/**` → `produits-service`) ou M1 en direct avec `M1_API_URL=http://localhost:8081`.

Démonstration locale (Keycloak de l'équipe, M1 lancé sur 8081) :

```bash
# à la racine du dépôt : RabbitMQ + Keycloak + MongoDB de M1
docker compose up -d rabbitmq keycloak m1-db m2-db m3-db m4-db m5-db m6-db m7-db
# M1 : voir Backend/m1-product-service/README.md (KEYCLOAK_ISSUER=http://localhost:8180/realms/dropflow)
cd Frontend
npm install
npm run dev          # .env.local : variables de .env.example + M1_API_URL=http://localhost:8081
# http://localhost:3000/products  — se connecter avec supplier1 / supplier1, merchant1 / merchant1, admin1 / admin1
```

Contrat de l'API : `Documentation/contracts/m1-product-stock/`.
