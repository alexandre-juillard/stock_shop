# stock-api

API REST de **PantryFlow** (gestion de garde-manger : stock, dates d'expiration, recettes, liste
de courses). Consommée par l'application mobile `stock-mobile`.

## Stack

Java 25 · Spring Boot 4 (Web MVC, Data JPA, Security, Validation, Actuator) · PostgreSQL 17 ·
Flyway · SpringDoc OpenAPI · Thymeleaf (emails et pages de compte) · Testcontainers · Docker.

## Prérequis

- Docker Desktop (Compose v2)
- JDK 25 uniquement pour lancer les tests ou l'application hors Docker (`mvnw` est fourni)
- Node.js 22+ uniquement pour les hooks de commit et le script de données de démonstration

## Configuration

Copier le modèle puis renseigner les valeurs (le fichier `.env` n'est jamais versionné) :

```powershell
Copy-Item .env.example .env
```

| Variable | Rôle |
|---|---|
| `SPRING_PROFILES_ACTIVE` | `dev` en local (Swagger, logs détaillés, Mailpit). Absent = `prod` |
| `DB_NAME`, `DB_USER`, `DB_PASSWORD`, `DB_PORT` | Base PostgreSQL (mot de passe obligatoire, même en dev) |
| `JWT_SECRET` | Secret de signature des JWT (64 octets aléatoires en base64) |
| `JWT_ACCESS_TOKEN_EXPIRATION`, `JWT_REFRESH_TOKEN_EXPIRATION`, `SESSION_DEFAULT_EXPIRATION` | Durées de session (ms) |
| `SMTP_*`, `MAIL_FROM` | Envoi des emails. Vide = Mailpit (Docker), interface sur http://localhost:8025 |
| `PUBLIC_BASE_URL` | URL de l'API placée dans les liens des emails. Pour ouvrir ces liens sur un téléphone : `http://<IP LAN du PC>:8080` |
| `GOOGLE_CLIENT_ID`, `GOOGLE_CLIENT_SECRET`, `OAUTH2_MOBILE_REDIRECT_URI` | Connexion Google (voir plus bas) |
| `EXPO_ACCESS_TOKEN` | Facultatif : jeton du service push Expo si la « sécurité renforcée » est activée sur expo.dev |
| `EXPIRATION_NOTIFICATION_CRON` | Heure du job de notification d'expiration (défaut : 8 h, Europe/Paris) |
| `PGADMIN_EMAIL`, `PGADMIN_PASSWORD`, `PGADMIN_PORT` | Interface pgAdmin (mot de passe obligatoire) |
| `SERVER_FORWARD_HEADERS_STRATEGY` | Facultatif. `native` par défaut : les en-têtes `X-Forwarded-*` ne sont acceptés que depuis une adresse privée (tunnel, reverse proxy) |

## Lancer en local (Docker)

```powershell
docker compose up -d --build
```

| Service | Adresse |
|---|---|
| API | http://localhost:8080 |
| Swagger UI | http://localhost:8080/swagger-ui.html |
| OpenAPI JSON | http://localhost:8080/v3/api-docs |
| Santé | http://localhost:8080/actuator/health |
| Mailpit (emails reçus) | http://localhost:8025 |
| pgAdmin | http://localhost:5050 |

PostgreSQL, Mailpit et pgAdmin ne sont publiés que sur la machine hôte (`127.0.0.1`) : ils ne sont pas joignables depuis le réseau local. Seule l'API (port 8080) l'est, pour l'app mobile.

Commandes utiles :

```powershell
docker compose logs -f api
```

```powershell
docker compose up -d --build api
```

```powershell
docker compose down
```

`docker compose down -v` supprime aussi les volumes (base, avatars, photos produits).

## Données de démonstration

Crée un compte activé avec catégories, produits en stock (dont produits proches de l'expiration
et sous leur seuil bas), recettes et liste de courses. À lancer sur une base où l'email n'existe
pas encore :

```powershell
node scripts/charger-donnees-demo.mjs --email moi@exemple.fr --prenom Alex --nom Martin
```

Le mot de passe du compte est demandé au clavier (saisie masquée) : il ne reste ainsi ni dans
l'historique du terminal ni dans la liste des processus. Pour un usage non interactif, il peut être
fourni dans la variable d'environnement `DEMO_PASSWORD`.

## Tests

Docker doit être démarré (Testcontainers).

```powershell
./mvnw test
```

La CI GitHub (`.github/workflows/ci.yml`) exécute `mvn verify` (tests, couverture JaCoCo, Spotless,
SpotBugs) et les analyses de vulnérabilités. Avant de commiter, formater le code :

```powershell
./mvnw spotless:apply
```

## Fonctionnement à connaître

- **Comptes** : inscription par email (lien d'activation) ou Google. Chaque compte reçoit une
  catégorie « Sans catégorie », non supprimable, qui accueille les produits d'une catégorie
  supprimée.
- **Liens des emails** : `/account/confirm` (activation) et `/account/reset-password` (nouveau mot
  de passe) sont des pages HTML servies par l'API.
- **Langue** : messages, emails et libellés (unités, catégorie par défaut) en français ou anglais,
  selon l'en-tête `Accept-Language` envoyé par l'application et la langue du compte.
- **Notifications push** : job quotidien qui envoie, via le service push d'Expo, la liste des
  produits proches de leur date d'expiration aux appareils enregistrés (`POST /api/push-tokens`).
- **Fichiers** : avatars et photos produits stockés dans des volumes Docker
  (`/app/uploads/avatars`, `/app/uploads/products`).

## Connexion Google

1. Google Cloud Console : créer un ID client OAuth de type « Application Web » et déclarer l'URI
   de redirection `{URL publique HTTPS de l'API}/api/auth/oauth2/callback`.
2. Renseigner `GOOGLE_CLIENT_ID` et `GOOGLE_CLIENT_SECRET` dans `.env`.
3. Google refuse les adresses IP privées : en développement, exposer l'API par un tunnel HTTPS
   (`cloudflared tunnel --url http://localhost:8080`) et utiliser son URL côté Google et côté app.
4. `OAUTH2_MOBILE_REDIRECT_URI` : `stockshop://oauth2/callback` avec l'APK de l'application,
   `exp://<IP LAN>:8081/--/oauth2/callback` avec Expo Go.

## Base de données

Schéma versionné par Flyway (`src/main/resources/db/migration`), appliqué au démarrage. Ne jamais
modifier une migration déjà exécutée : en ajouter une nouvelle (`V10__...sql`).

## Structure

Organisation par domaine (`category`, `product`, `stock`, `recipe`, `shoppinglist`, `user`,
`notification`, `quantity`), chacun avec ses couches `controller`, `dto`, `entity`, `mapper`,
`repository`, `service`. Transverse : `security`, `configuration`, `exception`, `common`.

## Contribuer

Convention de commit `[REF]type: message` vérifiée par des hooks Git : voir
[CONTRIBUTING.md](./CONTRIBUTING.md).
