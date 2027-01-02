# SoulM

A location-based dating website in English, Turkish, German, Spanish and French. People sign up after verifying their e-mail address, add photos (approved by a moderator), see approved members near them, ordered by how well they fit, and like them or pass. Two mutual likes make a match, and matched people can chat in real time, edit and delete their messages and send photos. Members can block and report each other, have their profile verified with a selfie, turn on two-step verification, download their data and appeal a ban.

Moderators approve members, review photos and selfies, and handle complaints and appeals. Managers administer the staff and see reports on activity and moderation. Two-step verification is mandatory for both.

## Repository layout

| Path | Contents |
|---|---|
| `backend/` | Spring Boot 4.2 REST and WebSocket API (Java 21, Maven wrapper, MySQL 8, Flyway) |
| `frontend/` | React 18 + TypeScript single-page app (Vite) |
| `frontend/e2e/` | Playwright end-to-end tests and the isolated Docker test stack |
| `deploy/` | Docker Compose deployment for one server, with monitoring, backup and restore |
| `.github/workflows/` | CI: tests, secret checks, a trial deployment and end-to-end tests |
| `docs/` | Database, security and historical documents (`docs/archive/` is outdated by design) |

The two applications are independent. They talk over HTTP (`/api/**`) and STOMP over WebSocket (`/chat`). To put them on a server, see [deploy/README.md](deploy/README.md).

## Prerequisites

- Git, Java 21 (Maven itself comes with the wrapper), Node.js 20 or later with npm
- MySQL 8 (spatial functions are required)
- Docker (for the backend integration tests and the end-to-end test stack)
- A Firebase service-account file for push notifications. **The backend does not start without it** (the test profiles switch Firebase off).
- An SMTP account for verification and password-reset e-mails
- Optional: AWS credentials, only if photos should be screened by AWS Rekognition (see `MODERATION_PROVIDER` below)

## Running locally

### 0. Get the code

```bash
git clone https://github.com/Fatihtkc/DatingWebsite.git
cd DatingWebsite
```

### 1. Database

Create an empty MySQL database. **Flyway** creates the tables on the first start from `backend/src/main/resources/db/migration`, and Hibernate only validates them. If you already have a database from before Flyway, read [docs/database/flyway.md](docs/database/flyway.md) **before** the first start: back up, compare the schema, then start.

```sql
CREATE DATABASE soulm_schema;
```

### 2. Backend (http://localhost:8080)

1. Set the secret **environment variables**: `DB_PASSWORD`, `JWT_SECRET`, `OTP_SECRET`, `MAIL_USERNAME` and `MAIL_PASSWORD`. They are required in every profile; no file holds secrets. [docs/security/secret-rotation.md](docs/security/secret-rotation.md) explains the formats and how to set them on Windows without leaking them into shell history.
2. Create the local, non-secret dev settings, and put the Firebase key at `src/main/resources/firebase-service-account.json` (gitignored, never packaged):

   ```bash
   cd backend
   cp src/main/resources/application-dev.properties.example src/main/resources/application-dev.properties
   ```

3. Start the backend:

   ```bash
   ./mvnw spring-boot:run          # Windows: mvnw.cmd spring-boot:run (starts the "dev" profile)
   ```

The first manager is created on an empty installation by [deploy/create-manager.sh](deploy/create-manager.sh); managers hire everybody else in the application. Staff set up an authenticator app at their first login.

There is **no default profile**:
- `./mvnw spring-boot:run` selects `dev` itself.
- IDE run configurations need `SPRING_PROFILES_ACTIVE=dev`.
- A packaged JAR needs `SPRING_PROFILES_ACTIVE=prod` plus `FIREBASE_CREDENTIALS=file:/path/to/key.json`.

Optional settings (environment variables):

| Variable | Default | Meaning |
|---|---|---|
| `MODERATION_PROVIDER` | `manual` | `manual`: every photo waits for a moderator. `aws`: photos are screened by AWS Rekognition first (credentials from the standard AWS chain). |
| `DB_POOL_SIZE` | `15` | Database connections per backend instance. Keep instances × size below MySQL's `max_connections`. |
| `MAIL_FROM` | the value of `MAIL_USERNAME` | The sender address of e-mails. |
| `FIREBASE_CREDENTIALS` | `classpath:firebase-service-account.json` | Where the Firebase service-account key is read from. |

In production (`prod` profile) the backend also requires `DB_URL`, `DB_USERNAME`, `CORS_ALLOWED_ORIGIN` (one https origin), `FRONTEND_URL` and `TRUSTED_PROXIES` (the reverse proxy that terminates TLS), and a shared Redis for rate limits and chat across instances (`REDIS_URL` with `rediss://`), or `RATE_LIMIT_STORE=memory` with `RATE_LIMIT_SINGLE_INSTANCE=true` for a single instance. It refuses to start with unsafe values. `backend/src/main/resources/application-prod.properties.example` lists them.

### 3. Frontend (http://localhost:3000)

```bash
cd frontend
npm install
cp .env.example .env.local      # VITE_API_BASE_URL, defaults to http://localhost:8080 in dev
npm run dev
```

Open the app at **http://localhost:3000**. The backend's CORS setting allows exactly that origin, so do not use `127.0.0.1` or another port.

Browser push notifications are optional: fill the seven `VITE_FIREBASE_*` values in `.env.local` (public web config and VAPID key of the same Firebase project as the backend key). Without them the push option is hidden. The real-browser check is described in [frontend/docs/web-push-manual-test.md](frontend/docs/web-push-manual-test.md).

## Builds and checks

| Where | Command | Result |
|---|---|---|
| `backend/` | `./mvnw compile` | Compile |
| `backend/` | `./mvnw test` | Unit and controller (slice) tests. Needs **no** MySQL, Firebase, AWS or Docker. |
| `backend/` | `./mvnw verify` | Also runs the integration tests (`*IT`) against MySQL and Redis in Docker (Testcontainers). **Needs a running Docker**; no local MySQL or secrets. |
| `backend/` | `./mvnw -DskipTests package` | `backend/target/backend-0.0.1-SNAPSHOT.jar` (contains no local config or Firebase key) |
| repo root | `bash backend/scripts/check-secrets.sh` | Secret hygiene check (files, JAR, environment, git history). It never prints values. |
| `frontend/` | `npm run typecheck` | TypeScript check |
| `frontend/` | `npm test` | Vitest unit and component tests |
| `frontend/` | `npm run lint` | ESLint |
| `frontend/` | `npm run build` | Static files in `frontend/dist/` |

### End-to-end tests (Playwright)

The end-to-end tests run against an isolated stack in Docker (its own MySQL on port 3307, Mailpit for e-mail, the backend JAR on 8080 with throwaway test secrets, Firebase off). Your development database is never used. The specs change the seeded data, so start a fresh stack before each browser:

```bash
cd frontend
npm run e2e:up            # build nothing, start the stack (add -Build via stack.ps1 to rebuild the JAR)
npm run e2e               # Chromium
npm run e2e:up && npm run e2e:firefox
npm run e2e:up && npm run e2e:webkit     # Playwright's WebKit; not a substitute for real Safari on macOS/iOS
npm run e2e:down
```

`npm run multi:up`, `npm run multi:verify` and `npm run multi:down` check two backend instances sharing one Redis (rate limits, presence and chat across instances).

### Synthetic test data

For trying the app by hand, the test stack can be filled with about 500 invented members, with photos, likes, matches, conversations, complaints and notifications, plus a seed moderator and manager:

```powershell
powershell -ExecutionPolicy Bypass -File frontend/e2e/stack/stack.ps1 up -Seed
```

The generated passwords are written only to the gitignored `frontend/e2e/.run/seed-credentials.properties`. The seeder refuses production and any database that is not an approved local test database. The profile photos are CC0 stock photos of models (`backend/seed/photos/CREDITS.md`), not real members.

## Configuration and secrets

- Secrets live only in environment variables; see [docs/security/secret-rotation.md](docs/security/secret-rotation.md). The credentials that once leaked in old commits were rotated and removed from the history; `check-secrets.sh` verifies that no plain-text secret remains.
- Never commit real credentials. `backend/src/main/resources/application-dev.properties` (non-secret local settings), `firebase-service-account.json`, `.env` and `.env.local` are gitignored. Commit only the `*.example` templates.
- Uploaded photos are stored in `backend/uploads/` (`file.upload-dir`). That folder is runtime data and is not tracked.
- Database dumps are never committed (see [docs/archive/README.md](docs/archive/README.md)).
