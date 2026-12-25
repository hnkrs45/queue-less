# QueueLess

Virtual queue for campus service desks. Students join from a link or QR code, track their place on a phone, and return when a counter calls them.

## Stack & Versions

| Layer | Component | Version |
|---|---|---|
| Runtime | Java | 25 (OpenJDK 25.0.5) |
| Backend | Spring Boot | 4.2.1 |
| OpenAPI | `springdoc-openapi-starter-webmvc-ui` | 3.3.0 |
| QR Codes | `com.google.zxing:core` & `javase` | 3.5.3 |
| Migrations | Flyway (`flyway-mysql`) | Managed by Spring Boot 4.2.1 (`12.11.0`) |
| DB Driver | `mysql-connector-j` | Managed by Spring Boot 4.2.1 (`26.10.0`) |
| Database | MySQL (local) / TiDB Cloud Starter (prod) | MySQL 8.0.16+ (tested on 26.7.0) |
| Frontend | React 19, TypeScript (strict), Vite 6, Tailwind CSS 4 | See `frontend/package.json` |
| Realtime | `@stomp/stompjs` | `^7.0.0` |
| E2E / A11y | Playwright + `@axe-core/playwright` | Chromium only, 1 worker |

## Repository Layout

```
/backend              Spring Boot 4.2.1 app, Dockerfile (NOT RUN locally), Flyway migrations
/frontend             React + TypeScript + Vite + Tailwind app, vercel.json
/docs                 PROGRESS.md, LATER.md, api-examples.md
scripts/local-setup.sql   Creates queueless, queueless_test, and queueless_app
scripts/rehearsal.mjs     20-visitor, 2-operator rehearsal script
docker-compose.yml    Optional MySQL + backend (NOT RUN locally)
.env.example          Environment variable names only (no values)
.github/workflows/ci.yml  GitHub Actions CI (MySQL service, docker compose config, Dockerfile build)
```

## Local Setup

1. **Create MySQL schemas and user** (edit the placeholder password in `scripts/local-setup.sql` first):
   ```bash
   /usr/local/mysql-26.7.0-macos15-arm64/bin/mysql -u root -p < scripts/local-setup.sql
   ```

2. **Start the backend**:
   ```bash
   export DB_PASSWORD="your-local-app-password"
   export SEED_ADMIN_EMAIL="admin@queueless.local"
   export SEED_ADMIN_PASSWORD="your-admin-password"
   ./backend/mvnw -f backend/pom.xml spring-boot:run
   ```
   Pilot seed data created automatically on first run:
   - Organization: `Campus Service Desk Pilot`
   - Department: `Examination Department`
   - Service: `Document Collection` (`DOC`), ID `00000000-0000-0000-0000-000000000100`, 09:00–17:00 IST, capacity 100, grace 180s
   - Counters: `Counter 1` (`...1001`) and `Counter 2` (`...1002`)

3. **Start the frontend**:
   ```bash
   npm --prefix frontend install
   npm --prefix frontend run dev
   ```
   Open `http://localhost:5173`.

## Running Tests

- **Backend unit tests** (no DB required):
  ```bash
  ./backend/mvnw -f backend/pom.xml -B test
  ```
- **Backend MySQL integration & concurrency tests** (requires `queueless_test` schema ending in `_test`):
  ```bash
  export TEST_DB_URL="jdbc:mysql://127.0.0.1:3306/queueless_test?connectionTimeZone=UTC&forceConnectionTimeZoneToSession=true&allowPublicKeyRetrieval=true&useSSL=false"
  export TEST_DB_USERNAME="queueless_app"
  export TEST_DB_PASSWORD="your-local-app-password"
  export TEST_DB_SCHEMA="queueless_test"
  ./backend/mvnw -f backend/pom.xml -B test
  ```
- **Frontend typecheck & build**:
  ```bash
  npm --prefix frontend run build
  ```
- **Playwright (Chromium only, 1 worker, 360px phone viewport)**:
  ```bash
  npm --prefix frontend run test:e2e
  ```

## API Examples

See [docs/api-examples.md](docs/api-examples.md).

## Deployment Checklist (Manual Steps)

1. **TiDB Cloud Starter**:
   - Create a Starter cluster and create both the production database and a separate test database whose name ends in `_test`.
   - Run the backend tests against the `_test` TiDB database before release.
   - Use TLS in `DB_URL` (`sslMode=VERIFY_IDENTITY&connectionTimeZone=UTC&forceConnectionTimeZoneToSession=true`).
2. **Render (Backend)**:
   - Connect the GitHub repo, set Docker build path to `./backend/Dockerfile`, single instance.
   - Set environment variables from `.env.example` (including `SPRING_PROFILES_ACTIVE=prod`, `CORS_ALLOWED_ORIGIN`, `PUBLIC_APP_URL`, `JWT_PRIVATE_KEY_PEM`, `JWT_PUBLIC_KEY_PEM`, `SEED_ADMIN_EMAIL`, `SEED_ADMIN_PASSWORD`).
   - Health check path: `/health` (does **not** query the database).
   - Pool size is capped at 3 connections with 5-minute max lifetime (`application-prod.yml`).
3. **Vercel (Frontend)**:
   - Set root directory to `frontend`.
   - Set `VITE_API_BASE_URL` and `VITE_WS_URL` only.
   - `frontend/vercel.json` rewrites all routes to `index.html` so QR links survive page refreshes.
4. **Verify deployed app**:
   - Run `scripts/rehearsal.mjs` with 20 synthetic accounts and 2 operators.
   - Confirm zero duplicate assignments and call-to-board latency < 5s.
   - Confirm the public board contains no names, emails, user IDs, or ticket UUIDs.
