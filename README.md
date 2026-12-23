# SoulM

A location-based dating website. People sign up after verifying their e-mail address, add photos (screened automatically), see approved members near them and like them. Two mutual likes make a match, and matched people can chat in real time. Moderators approve members, review photos and handle complaints; managers administer the staff.

## Repository layout

| Path | Contents |
|---|---|
| `backend/` | Spring Boot 3.4 REST and WebSocket API (Java 21, Maven wrapper, MySQL 8) |
| `frontend/` | React 18 + TypeScript single-page app (Vite) |
| `docs/archive/` | Historical documents only (see its README) |

The two applications are independent. They talk over HTTP (`/api/**`) and STOMP over WebSocket (`/chat`).

## Prerequisites

- Java 21 (Maven itself comes with the wrapper)
- Node.js 20 or later, with npm
- Docker (only for the backend integration tests, `./mvnw verify`)
- MySQL 8 (spatial functions are required)
- A Firebase service-account file for push notifications. **The backend does not start without it.**
- Optional: AWS credentials for photo screening with Rekognition. Without them, uploaded photos wait for manual approval.
- An SMTP account for verification and password-reset e-mails

## Running locally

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

There is **no default profile**:
- `./mvnw spring-boot:run` selects `dev` itself.
- IDE run configurations need `SPRING_PROFILES_ACTIVE=dev`.
- A packaged JAR needs `SPRING_PROFILES_ACTIVE=prod` plus `FIREBASE_CREDENTIALS=file:/path/to/key.json`.

AWS credentials always come from the standard AWS credential chain.

### 3. Frontend (http://localhost:3000)

```bash
cd frontend
npm install
cp .env.example .env.local      # VITE_API_BASE_URL, defaults to http://localhost:8080 in dev
npm run dev
```

Open the app at **http://localhost:3000**. The backend's CORS setting allows exactly that origin, so do not use `127.0.0.1` or another port.

## Builds and checks

| Where | Command | Result |
|---|---|---|
| `backend/` | `./mvnw compile` | Compile |
| `backend/` | `./mvnw test` | Unit and controller (slice) tests. Needs **no** MySQL, Firebase, AWS or Docker. |
| `backend/` | `./mvnw verify` | Also runs the integration tests (`*IT`) against MySQL in Docker (Testcontainers). **Needs a running Docker** (e.g. Docker Desktop); no local MySQL or secrets. |
| `backend/` | `./mvnw -DskipTests package` | `backend/target/backend-0.0.1-SNAPSHOT.jar` (contains no local config or Firebase key) |
| repo root | `bash backend/scripts/check-secrets.sh` | Secret hygiene and rotation check. It never prints values. |
| `frontend/` | `npm run typecheck` | TypeScript check |
| `frontend/` | `npm test` | Vitest unit tests |
| `frontend/` | `npm run lint` | ESLint |
| `frontend/` | `npm run build` | Static files in `frontend/dist/` |

## Configuration and secrets

- Secrets live only in environment variables; see [docs/security/secret-rotation.md](docs/security/secret-rotation.md), which also covers the pending rotation of credentials that leaked in old commits.
- Never commit real credentials. `backend/src/main/resources/application-dev.properties` (non-secret local settings), `firebase-service-account.json`, `.env` and `.env.local` are gitignored. Commit only the `*.example` templates.
- Uploaded photos are stored in `backend/uploads/` (`file.upload-dir`). That folder is runtime data and is not tracked.
