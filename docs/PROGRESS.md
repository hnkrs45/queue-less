# QueueLess — Progress Log

Last updated: 2026-12-30

## Review of 30 December 2026 (branch `alerts-and-fixes`)

**Fixed:** opening hours stored shifted by the computer's time zone; no service or administrator on an empty production database; malformed or missing input returning 500; an unfinished earlier day becoming unreachable; the ticket page breaking on Android when called; pages going blank during an outage; no live updates on the desk and admin screens; removed staff still able to act on a held counter; instant sign-out on a device with a fast clock; no limit on failed sign-ins.

**Added:** email alerts (Brevo) with a confirmed address, phone and browser push alerts, an alert outbox (V13 to V15), admin screens for services, counters, counter reassignment, staff and full reports, a page for unknown addresses, `scripts/generate-keys.mjs`, a browser test job in CI. No new dependency.

**Checked on a private, temporary MySQL 26.7.0:**
- `./backend/mvnw -f backend/pom.xml -B test`: 48/48 passed.
- `npm --prefix frontend run build`: passed.
- `npm --prefix frontend run test:e2e`: 12/12 passed (visit, missed turn, cancellation, lost connection, email alert to a stand-in server, session expiry, admin setup, public pages, push display).
- Production profile on an empty database with generated keys, then `scripts/rehearsal.mjs`: 20 served, 0 duplicates, slowest call visible over REST in 26 ms. Tickets survived a restart.

**NOT RUN:** GitHub Actions, both Docker files, TiDB, a real Brevo email, a push message through a real phone.

The sections below describe the first version.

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
- `./backend/mvnw -f backend/pom.xml -B test` against local MySQL 26.7.0 (`queueless_test`): **22/22 tests passed** (0 failures, 0 errors, 0 skipped) in 18.46s.
  - All 12 Flyway migrations applied and validated with Hibernate `ddl-auto=validate`.
  - Direct SQL constraint tests, 50-simultaneous-joins race (10/40), 100-round 2-counter race (1 winner / 1 × 204 + replay), idempotency replay/conflict, finalize `DAY_ENDED`, zero-denominator reports all passed.
- `npm --prefix frontend run build`: `tsc -b && vite build` passed (0 errors, 495 ms).
- `npm --prefix frontend run test:e2e` (Playwright Chromium, 1 worker, 360px phone viewport, notifications denied): **2/2 passed** (3.7s, 0 serious/critical `@axe-core/playwright` violations).
- Docker: NOT INSTALLED (`backend/Dockerfile` and `docker-compose.yml` are **NOT RUN**).

## Still Open
- GitHub Actions CI run after push (MySQL service container, `docker compose config`, Docker image build).
- Deployed-app checks on TiDB Cloud Starter + Render + Vercel.
