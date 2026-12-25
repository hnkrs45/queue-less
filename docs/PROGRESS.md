# QueueLess — Progress Log

Last updated: 2026-12-25

## Built
- `AGENTS.md` saved at repo root (Java 25 / Spring Boot 4.2.1 / MySQL / TiDB Cloud Starter).
- Repository files: `scripts/local-setup.sql`, `scripts/rehearsal.mjs`, `.env.example`, `.gitignore`, `docs/LATER.md`, `docs/api-examples.md`, `README.md`, `backend/Dockerfile` (**NOT RUN**), `docker-compose.yml` (**NOT RUN**), `.github/workflows/ci.yml`.
- Backend (`Spring Boot 4.2.1`, Java 25, Maven Wrapper 3.4.0):
  - 12 single-change Flyway migrations (`V1`–`V12`) with `BINARY(16)` UUID PKs, `DATETIME(6)` UTC timestamps, `RESTRICT` FKs, and generated-column partial unique indexes.
  - `common`: UTC `Clock`, exact-origin CORS, OpenAPI 3.3.0, `/health` (no DB query), `application/problem+json` error handler, RSA JWT via `spring-boot-starter-security-oauth2-resource-server`.
  - `identity`: org, department, user, staff assignments, visitor-only register, login, `/me`, pilot + env-var admin seeder.
  - `configuration`: services, counters, pilot `DOC` service + 2 counters seeder, ZXing QR PNG endpoint.
  - `ticketing`: `READ COMMITTED` transactions with deadlock/lock-timeout retry (3 attempts), strict `daily_queues -> counters -> tickets` lock order, idempotency replay/conflict, full transition rules, finalize with `DAY_ENDED`, wait estimate calculator, `AFTER_COMMIT` domain event.
  - `notifications`: STOMP WebSocket with JWT `CONNECT` auth, `SUBSCRIBE` authorization interceptor, client `SEND` frame rejection, `AFTER_COMMIT` broadcaster.
  - `reporting`: mean wait/service time, completed by counter, joins by local hour, day-end abandonment (`null` on zero denominator).
  - Unit tests: `TestSchemaGuardTest`, `WaitEstimateCalculatorTest`, `TicketingRulesUnitTest`, `StompSecurityInterceptorTest`.
  - MySQL integration & concurrency test suite: `QueueLessMySqlIntegrationTest` (ready to run against `queueless_test`).
- Frontend (React 19 + TypeScript strict + Vite 6 + Tailwind CSS 4 + React Router + `@stomp/stompjs`):
  - In-memory JWT auth context with 5-min expiry warning and redirect back to ticket route.
  - STOMP live update hook with revision-gap REST resync and automatic 15s polling fallback.
  - Pages: Services list, Public Service (join confirmation + idempotency key), Live Ticket (return prompt at ≤ 2, call countdown, opt-in browser notifications, cancel, feedback), My Tickets, Public Board, Operator Desk, Admin Console (queue control, activity log, reports, departments, staff assignments), Printable QR Page.
  - `frontend/vercel.json`, `frontend/playwright.config.ts`, `frontend/e2e/queueless.spec.ts` (`@axe-core/playwright`).

## Checked
- `./backend/mvnw -f backend/pom.xml -B test`: **15/15 unit tests passed** (BUILD SUCCESS).
- Docker: NOT INSTALLED (`backend/Dockerfile` and `docker-compose.yml` are **NOT RUN**).

## Still Open
- User runs `scripts/local-setup.sql` as MySQL root (with chosen local password) so `QueueLessMySqlIntegrationTest` can execute against `queueless_test`.
- Frontend `npm --prefix frontend run build` and Playwright Chromium E2E run (waiting on `npm install`).
- GitHub Actions CI run after push (MySQL service container, `docker compose config`, Docker image build).
- Deployed-app checks on TiDB Cloud Starter + Render + Vercel.
