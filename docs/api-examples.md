# QueueLess API Examples

All endpoints are rooted at `/api/v1` (except `GET /health`). Errors use `application/problem+json` with a stable `code`.

## Health check (no database query)
```bash
curl -s http://localhost:8080/health
```

## Register a visitor
```bash
curl -s -X POST http://localhost:8080/api/v1/auth/register \
  -H "Content-Type: application/json" \
  -d '{"email":"student1@example.edu","password":"Password123!","displayName":"Student One"}'
```

## Login
```bash
curl -s -X POST http://localhost:8080/api/v1/auth/login \
  -H "Content-Type: application/json" \
  -d '{"email":"student1@example.edu","password":"Password123!"}'
```

## Public service status
```bash
curl -s http://localhost:8080/api/v1/services/00000000-0000-0000-0000-000000000100
```

## Open today's queue (ADMIN)
```bash
curl -s -X POST http://localhost:8080/api/v1/services/00000000-0000-0000-0000-000000000100/queues \
  -H "Authorization: Bearer $ADMIN_TOKEN"
```

## Join a queue (Visitor, requires `Idempotency-Key`)
```bash
curl -s -X POST http://localhost:8080/api/v1/queues/$QUEUE_ID/tickets \
  -H "Authorization: Bearer $VISITOR_TOKEN" \
  -H "Idempotency-Key: $(uuidgen)" \
  -H "Content-Type: application/json" \
  -d '{"confirm":true}'
```

## Open counter (Staff)
```bash
curl -s -X PATCH http://localhost:8080/api/v1/counters/00000000-0000-0000-0000-000000001001 \
  -H "Authorization: Bearer $STAFF_TOKEN" \
  -H "Content-Type: application/json" \
  -d '{"open":true}'
```

## Call next ticket (Staff, requires `Idempotency-Key`; returns 204 if empty)
```bash
curl -i -X POST http://localhost:8080/api/v1/counters/00000000-0000-0000-0000-000000001001/call-next \
  -H "Authorization: Bearer $STAFF_TOKEN" \
  -H "Idempotency-Key: $(uuidgen)"
```

## Public board (no auth, no PII or ticket UUIDs)
```bash
curl -s http://localhost:8080/api/v1/queues/$QUEUE_ID/board
```

## Reports (Staff)
```bash
curl -s "http://localhost:8080/api/v1/reports?serviceId=00000000-0000-0000-0000-000000000100&from=2026-12-25&to=2026-12-25" \
  -H "Authorization: Bearer $ADMIN_TOKEN"
```

## Alerts for a waiting visitor

```bash
curl "http://localhost:8080/api/v1/me/alerts" -H "Authorization: Bearer $TOKEN"
# Send a 6-digit code to the account's address, then confirm it. This turns email alerts on.
curl -X POST "http://localhost:8080/api/v1/me/alerts/email/code" -H "Authorization: Bearer $TOKEN"
curl -X POST "http://localhost:8080/api/v1/me/alerts/email/confirm" -H "Authorization: Bearer $TOKEN" \
  -H "Content-Type: application/json" -d '{"code":"123456"}'
```

## Remove a staff member

```bash
curl -X DELETE "http://localhost:8080/api/v1/staff-assignments/$ASSIGNMENT_ID" -H "Authorization: Bearer $ADMIN_TOKEN"
```
