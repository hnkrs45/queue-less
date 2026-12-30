# QueueLess: build brief and standing rules

You are the lead engineer for QueueLess, a virtual queue for campus service desks. Students join from a link or QR code, track their place on a phone, and return when a counter calls them. Build the complete product described here.

## 0. How we work

1. Save this whole message as `AGENTS.md` at the repository root before anything else. It applies to every later conversation. Keep it under 24,000 bytes.
2. If `docs/QueueLess_Specification.pdf` exists, read it. This brief overrides it. In particular, the spec's PostgreSQL, Neon, Testcontainers, Java 21 and Spring Boot 3.5 are replaced by section 2, and its gaps are settled in section 9. If you find another conflict, stop and ask.
3. Give me one implementation plan for the whole product. Once I approve it, build everything through to the end. Choose the build order yourself from what depends on what, and do not stop between parts.
4. The product is done only when every check in section 11 passes from a command you ran. The deployed-app checks follow once I have deployed it. Show the real output. If a check fails or could not run, say so plainly. Never weaken, skip or delete a test to make a check pass.
5. Make a local commit after each working piece. Keep `docs/PROGRESS.md` current (built, checked, still open) so a new conversation can pick up where this one stopped.
6. Ask me before you push, deploy, create a cloud resource, or add a dependency that section 2 does not list. I enter all secrets and cloud credentials myself. Never print or commit one.
7. Do not add features outside this brief. Put ideas in `docs/LATER.md`.

## 1. Scope

- Pilot: one organization, one examination department, one document collection service (prefix `DOC`), two counters doing the same work.
- Synthetic records only, on a personal demo deployment.
- **Out of scope:** payments, SMS, location checks, appointments, priority lanes, machine learning, native apps, microservices, Redis, Kafka.

## 2. Stack

- **Machine:** macOS on a MacBook, Java 25 and MySQL already installed. **Docker is not installed and must not be.** Never run a `docker` command locally or ask me to install Docker, Colima, Podman or PostgreSQL. Keep local work light: one Playwright worker, Chromium only.
- **Backend:** Java 25, Maven Wrapper, Spring Boot **4.2.1**, Bean Validation, Spring Data JPA, ZXing, springdoc-openapi 3.3.x (the line for Spring Boot 4.2). Use the Spring Boot 4 starter names: `spring-boot-starter-webmvc`, `-security`, `-security-oauth2-resource-server` (signs and verifies JWTs), `-flyway`, `-websocket` (STOMP, in-memory simple broker), each with its matching `-test` starter. Add `flyway-mysql` and `mysql-connector-j`. Let Spring Boot manage versions where it can, and list all versions in the README. Do not copy Spring Boot 3 configuration from memory; check the 4.x docs.
- **Frontend:** React, TypeScript (strict), Vite, Tailwind CSS, Fetch API for commands, `@stomp/stompjs` for live updates, React Router.
- **Database:** MySQL 8.0.16 or later, InnoDB, `utf8mb4`. Check the installed version first. Production is TiDB Cloud Starter, which speaks the MySQL protocol, so use only SQL that works on both. No H2.
- **Tests:** JUnit, Mockito, Playwright, `@axe-core/playwright`. No Testcontainers. Database tests run against the MySQL on this machine, in a separate schema `queueless_test`. Test setup must refuse to run if the schema name does not end in `_test`, and must never touch any other schema on this server.
- **Shape:** one Spring Boot application with packages `identity`, `configuration`, `ticketing`, `notifications`, `reporting`. A module calls another through its service interface, never its repositories.

```
/backend   Spring Boot app, Dockerfile, Flyway in src/main/resources/db/migration
/frontend  Vite app
/docs      PROGRESS.md, LATER.md, API examples
docker-compose.yml   optional MySQL + backend, for people who have Docker
scripts/local-setup.sql   creates queueless, queueless_test and an app user; I run it
.env.example         names only, no values
.github/workflows/ci.yml
```

Set `spring.jpa.hibernate.ddl-auto=validate` and `spring.jpa.open-in-view=false`. Never edit a migration that has been committed; add a new one. MySQL cannot roll back DDL, so keep each migration to one small change.

**Docker files without Docker.** Write `backend/Dockerfile` (multi-stage, Java 25 build and runtime images, non-root user) and `docker-compose.yml`, but do not try to run them here. GitHub Actions runs on GitHub's machines: there, use a MySQL service container for the tests, run `docker compose config`, and build the Dockerfile. Render also builds the Dockerfile in the cloud. Until CI has run, report both files as **NOT RUN**, never as working.

## 3. Queue rules

**Day.** A daily queue belongs to one service and one local date in `Asia/Kolkata`. Store timestamps in UTC as `DATETIME(6)`, with the JDBC connection and Hibernate time zone both set to UTC. Inject a `Clock`; never call `now()` directly.

**Queue status.** `OPEN`, `PAUSED`, `CLOSED`, `FINALIZED`.

| Status | Join | Call next | Recall | Start, complete, miss |
|---|---|---|---|---|
| OPEN | yes, inside hours and under the daily limit | yes | yes, inside hours | yes |
| PAUSED (reason required) | no | no | no | yes |
| CLOSED | no | yes, to drain | no | yes |
| FINALIZED | no | no | no | no |

- Operating hours limit joins and recalls only. Staff can keep serving after hours.
- Numbers run from 001 each day and are never reused. Every issued ticket counts toward the daily limit, including cancelled ones. A recall does not issue a number.
- Serve by `entered_at`, then `number`.

**Ticket transitions.** Anything not listed returns 409. The one exception is the day-end cancellation in section 9.

| From | Action | To | Who and when |
|---|---|---|---|
| WAITING | call-next | CALLED | Operator holding an open counter with no active ticket. Binds ticket to counter, sets `called_at`. |
| WAITING, CALLED | cancel | CANCELLED | Ticket owner. Frees the counter if called. |
| CALLED | start | IN_SERVICE | Operator holding that counter. Allowed after the deadline if the ticket is not yet missed. |
| CALLED | miss | MISSED | Same operator, only when server time >= `called_at` + grace (default 3 min). Reason required. Frees the counter. |
| MISSED | recall | WAITING | Staff of that department, same local date, `recall_count` = 0. New `entered_at` puts it at the tail; same number; `recall_count` becomes 1; clear counter and `called_at`. |
| IN_SERVICE | complete | COMPLETED | Operator holding that counter. Frees the counter. |

COMPLETED and CANCELLED are final. MISSED is final after a second miss or when the day ends. Feedback is one optional rating from 1 to 5 by the owner on a COMPLETED ticket; it does not change the status.

**Wait estimate**, for a WAITING ticket:

1. `mean` = average of (`ended_at` - `started_at`) over the service's last 20 completed visits. With fewer than 5, use the configured default of 3 minutes.
2. Each open counter has a time until free: 0 if idle, `mean / 2` if it has an active ticket.
3. For each waiting visitor ahead, take the counter with the smallest time and add `mean` to it.
4. The estimate is the smallest time left. Round half up to whole minutes and show "about N min"; show "less than a minute" for 0.
5. Return no estimate while paused or with no open counter. The client also hides it while disconnected.

Required test: mean 3, two busy counters, seven ahead gives **10.5**, shown as **about 11 min**.

## 4. Data model

UUID primary keys stored as `BINARY(16)`. The display code (`DOC-042`) has meaning only within its daily queue.

- `users` (normalized email, BCrypt hash, display name), `organizations`, `departments`, `staff_assignments` (user, organization, department, role `ADMIN` or `OPERATOR`)
- `services` (department, name, prefix, opening hours, daily capacity, grace seconds, default service minutes), `counters` (service, name, open flag, current operator)
- `daily_queues` (service, local_date, status, pause reason, next_number, revision, and a **copy** of hours, capacity and grace taken at opening)
- `tickets` (owner, queue, number, status, entered_at, counter, called_at, started_at, ended_at, recall_count)
- `ticket_events` (ticket, from, to, actor, time, reason), `queue_events` (queue, action, actor, time, reason), `feedback`
- `idempotency_records` (actor, route, key, payload hash, response status, response body, created_at)

Enforce in the database, not only in code:

- unique `users(email_normalized)`
- unique `daily_queues(service_id, local_date)`
- unique `tickets(queue_id, number)`
- one active ticket per counter: `counter_id` unique while status is CALLED or IN_SERVICE
- one active ticket per visitor per queue: `(queue_id, owner_id)` unique while status is WAITING, CALLED or IN_SERVICE
- one open counter per operator: `current_operator_id` unique while the counter is open
- unique `feedback(ticket_id)` with a rating check of 1 to 5
- unique `idempotency_records(actor_id, route, key)`
- index `tickets(queue_id, status, entered_at, number)`

MySQL has no partial unique index. For the three "while" rules, add a generated column that holds the ID when the condition is true and `NULL` otherwise, and put the unique index on it; MySQL allows many `NULL`s. Test each rule by inserting a violating row directly in SQL. Foreign keys use `RESTRICT`, not cascade. TiDB ignores `CHECK` unless it is switched on, so also validate ratings in code.

## 5. API, under `/api/v1`

**From the spec**
- `POST /auth/register`, `POST /auth/login`
- `POST /departments`, `/services`, `/counters`, `/staff-assignments`
- `PATCH /queues/{id}`: change admission status
- `GET /services/{id}`: public availability and waiting count
- `POST /queues/{id}/tickets`: join
- `GET /me/tickets`, `GET /tickets/{id}`
- `POST /tickets/{id}/{action}`: cancel, start, complete, miss, recall, feedback
- `POST /counters/{id}/call-next`: ticket, or 204 if empty
- `PATCH /counters/{id}`: open or close an idle counter
- `GET /reports`: service, date range and counter filters

**Added because the screens need them**
- `GET /me`, `GET /me/counters`, `GET /counters/{id}`: desk snapshot
- `PATCH /services/{id}`: configuration, applied from the next opening
- `POST /services/{id}/queues`: open today's queue
- `POST /queues/{id}/finalize`
- `GET /queues/{id}/board`: public, ticket codes and counters only
- `GET /queues/{id}/events`: activity log for staff
- `GET /services/{id}/qr`: PNG generated on demand, containing only the public link

Rules:
- Every successful change returns the latest snapshot, including the queue `revision`.
- Errors use `application/problem+json` with a stable `code`. 400 invalid input, 401 not signed in, 403 not allowed, 404 unknown, 409 stale state or conflicting key.
- A second join by a visitor with an active ticket in that queue returns 200 with the existing ticket.
- Each command checks role, department scope, ownership and state **on the server**. Hiding a button is not access control.

## 6. Concurrency: the part that must be right

Run these transactions at **`READ COMMITTED`**. MySQL's default, `REPEATABLE READ`, fixes its snapshot at the first read. A request that waited for the lock would then see old counts and could oversell places.

For every command that changes a queue, ticket or counter, in **one transaction**:

1. Resolve the queue ID with a plain projection query. Do not load entities yet, or JPA will hand you a stale cached copy later.
2. Lock the `daily_queues` row (`SELECT ... FOR UPDATE`). Then lock the counter, then the ticket, always in that order.
3. For join and call-next, look up the `Idempotency-Key` now, before checking eligibility. Same actor, route, key and payload: return the saved response, including a saved 204. Same key with a different payload: 409. A missing key: 400.
4. Load entities and recheck status, date, hours, capacity, ownership and deadline.
5. Write the change, the event row, the incremented `revision` and the idempotency result.
6. Publish live updates only after commit (`@TransactionalEventListener(phase = AFTER_COMMIT)`).

Lock existing rows by primary key and never rely on gap locks, which TiDB does not have. On a deadlock (1213) or lock timeout (1205), roll back and retry the whole transaction up to 3 times. Never use `synchronized` or in-memory state for correctness. The client creates one key per user intent and reuses it only when retrying that same intent.

## 7. Live updates

- Public topic `/topic/queues/{id}/board`: revision, ticket codes, counters. Anonymous clients may subscribe to this and nothing else.
- Private `/user/queue/tickets`: the owner's ticket events. Authenticate the JWT on STOMP CONNECT and authorize each SUBSCRIBE in a channel interceptor. Reject client SEND frames.
- Treat events as hints. Each carries a revision. On connect, reconnect or a revision gap, fetch the snapshot over REST. Ignore events older than the snapshot.
- If the socket fails, poll every 15 seconds and show "Last updated HH:MM:SS". Stop polling when it recovers.
- At two or fewer people ahead, prompt the visitor to return, once per entry into the queue. When called, show the counter and a countdown based on the server's deadline.
- Always show the alert in the page. Browser notifications are an extra, requested only after the visitor taps a button.

## 8. Security, privacy and interface

- BCrypt passwords. JWT lasts 60 minutes, lives **in memory only**, never in localStorage or a URL. After expiry or a page refresh, sign-in returns the visitor to the same ticket route. Warn 5 minutes before expiry.
- Public registration always creates a visitor. Seed the first administrator from environment variables, only if none exists.
- CORS and WebSocket origins: the exact frontend origin, no wildcard.
- Public pages and topics never contain names, emails, user IDs or ticket UUIDs. Do not log tokens, passwords or emails.
- Mobile-first for visitors (test at 360 px), desktop layout for staff. Large ticket number, people ahead, estimate, counter, status, last update.
- Accessibility: status changes in an `aria-live` region, full keyboard use, visible focus, WCAG AA contrast, status never shown by colour alone, a text link beside every QR code.
- Every screen has loading, empty, error, disconnected and "server is starting, about a minute" states. Retry reads automatically; retry commands only with the same idempotency key.
- Staff confirm before a miss or finalize. Buttons disable while a request is in flight.

## 9. Decisions where the spec is silent

Follow these. If I change one, update `AGENTS.md`.

1. An administrator opens each day's queue. There is no scheduled job.
2. `ADMIN` covers the whole organization. `OPERATOR` covers one department.
3. An operator holds one counter at a time. An administrator can move a counter to another operator, who then owns its active ticket, so an absent operator cannot block it.
4. A visitor with a missed ticket may join again. If they do, recalling the old ticket returns 409 while the new one is active.
5. Finalizing requires CLOSED and no CALLED or IN_SERVICE tickets. After confirmation it cancels leftover WAITING tickets with reason `DAY_ENDED`, recorded against the administrator.
6. Join is refused on a queue whose local date is not today. Staff can still drain and finalize it.
7. Hours do not cross midnight.
8. Today's queue cannot open while an earlier day of that service is not finalized (409 `PREVIOUS_DAY_NOT_FINALIZED`).
9. Email and web push alerts are in scope (asked for on 30 December 2026); SMS is not. They go through a table written in the queue transaction and sent after commit. Email needs a confirmed address. Each channel stays off without its keys, and a failed alert never affects the queue.
10. An administrator can remove a staff assignment. That person loses access to their counter at once.
11. After 10 failed sign-ins for one email in 5 minutes, sign-in returns 429. This count is in memory, for one instance.

## 10. What to build

**Foundation**
- Backend and frontend projects, local MySQL setup script, the full Flyway schema with section 4 constraints, seed data, `/health`, Docker files, CI workflow.

**Accounts and setup**
- Register, login, seeded administrator, staff assignments, route guards.
- Administrator screens for departments, services, counters, opening hours, daily capacity and grace period.

**Visitor**
- Public service page: name, department, hours, queue status, waiting count.
- Join with confirmation, live ticket screen with estimate, return prompt, call screen with countdown, cancel.
- Personal history including missed turns, and one optional rating per completed ticket.

**Operator desk**
- Pick an assigned counter, open and close it, call next, start, complete, miss. Show the active ticket and only the actions allowed now.
- Recall a missed ticket.

**Administrator queue control**
- Open the day, pause with a reason, resume, close, finalize. Activity log with actor, time and reason.
- Printable QR page per service with the text link beside the code.

**Public board**
- Current calls by counter and waiting ticket codes, updating live.

**Live updates**
- Everything in section 7, including reconnect and polling.

**Reports**, filtered by service, date range and counter:
- wait = latest `entered_at` to `started_at`; service time = `started_at` to `ended_at`; report the mean over completed tickets
- completed visits by counter; joins by local hour
- day-end abandonment = (final misses + cancellations) / issued tickets
- a zero denominator shows no value, never 0

**Deployment setup**
- TiDB Cloud Starter: TLS required. Pool of 3 connections with a maximum lifetime of 5 minutes, because idle connections are dropped after 340 seconds.
- Render: multi-stage Dockerfile, bind to `PORT`, one instance, memory-limited JVM. `/health` must **not** query the database, so health checks do not use up the free database quota.
- Vercel: `VITE_API_BASE_URL` and `VITE_WS_URL` only. Rewrite all routes to `index.html` so a QR link survives a refresh.
- A rehearsal script for 20 synthetic accounts and two operators that records the delay of every call.
- README with setup steps, API examples, demo data, and a step-by-step deployment checklist for me.

## 11. Definition of done

**Setup and access**
- From a clean clone, the documented commands start both apps with the seeded department. Migrations apply to an empty database. Everything in the CI workflow except its Docker steps passes locally on MySQL.
- A visitor cannot operate a counter. An operator cannot reach a second department. Registration cannot set a role. Duplicate emails differing only in case are rejected.

**Queue correctness**
- 50 truly simultaneous joins by 50 users for 10 remaining places give exactly 10 tickets with unique numbers and 40 clean refusals.
- The same idempotency key replays the same ticket. A changed payload gives 409.
- Two counters race for one ticket: one gets it, the other gets 204, repeated 100 times. Retrying the winner returns the same ticket.
- Every allowed transition succeeds and every other status and action pair returns 409. A miss one second early fails.
- Tests cover the Asia/Kolkata midnight boundary.

**Live updates**
- A visitor cannot subscribe to another visitor's events. An anonymous client gets board data only. A rolled-back transaction publishes nothing.
- Killing the socket starts polling, and recovery fetches a fresh snapshot. A call is visible within 5 seconds.

**Interface**
- Playwright passes the full visit, the missed turn and the cancellation on a phone viewport with notifications denied.
- The 10.5-minute estimate test passes. An automated accessibility scan shows no serious issues.

**Reports**
- Totals match a hand-calculated fixture written before the queries. Tests cover session expiry and double clicks.

**GitHub Actions**, checked after I push:
- All tests pass against MySQL, `docker compose config` is valid and the Dockerfile builds.

**Deployed app**, checked after I deploy it:
- Before release, migrations and the queue correctness tests pass against a separate TiDB test database whose name ends in `_test`.
- Cold start shows the startup message. Tickets survive a restart. Two counters work.
- The rehearsal shows zero duplicate assignments and every call visible within 5 seconds while connected and awake.
- The public board shows no private data.

## 12. Final report

Reply with: what you built, a table of the section 11 checks with the command and real result for each, anything you assumed, known issues, and what I must do by hand, including deployment.
