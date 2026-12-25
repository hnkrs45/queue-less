/**
 * QueueLess Rehearsal Script
 * Simulates 20 synthetic visitor accounts joining a queue and 2 operators
 * racing to call & complete tickets, recording call-to-visibility latency
 * and verifying zero duplicate ticket assignments.
 *
 * Usage:
 *   API_BASE_URL=http://localhost:8080 \
 *   ADMIN_EMAIL=admin@queueless.local \
 *   ADMIN_PASSWORD=... \
 *   SERVICE_ID=00000000-0000-0000-0000-000000000100 \
 *   node scripts/rehearsal.mjs
 */

const API_BASE = (process.env.API_BASE_URL || 'http://localhost:8080').replace(/\/+$/, '')
const ADMIN_EMAIL = process.env.ADMIN_EMAIL || ''
const ADMIN_PASSWORD = process.env.ADMIN_PASSWORD || ''
const SERVICE_ID = process.env.SERVICE_ID || '00000000-0000-0000-0000-000000000100'
const VISITOR_COUNT = 20

if (!ADMIN_EMAIL || !ADMIN_PASSWORD) {
  console.error('Set ADMIN_EMAIL and ADMIN_PASSWORD environment variables.')
  process.exit(1)
}

async function req(path, { method = 'GET', token, body, idemKey } = {}) {
  const headers = { 'Content-Type': 'application/json' }
  if (token) headers['Authorization'] = `Bearer ${token}`
  if (idemKey) headers['Idempotency-Key'] = idemKey
  const res = await fetch(`${API_BASE}${path}`, {
    method,
    headers,
    body: body ? JSON.stringify(body) : undefined,
  })
  const text = await res.text()
  const data = text ? JSON.parse(text) : null
  if (!res.ok && res.status !== 204) {
    throw new Error(`${method} ${path} failed (${res.status}): ${text}`)
  }
  return { status: res.status, data }
}

async function registerOrLogin(email, password, displayName) {
  try {
    const r = await req('/api/v1/auth/register', {
      method: 'POST',
      body: { email, password, displayName },
    })
    return r.data
  } catch {
    const r = await req('/api/v1/auth/login', {
      method: 'POST',
      body: { email, password },
    })
    return r.data
  }
}

async function main() {
  console.log(`Running QueueLess rehearsal against ${API_BASE}`)
  const admin = (await req('/api/v1/auth/login', {
    method: 'POST',
    body: { email: ADMIN_EMAIL, password: ADMIN_PASSWORD },
  })).data

  const svc = (await req(`/api/v1/services/${SERVICE_ID}`)).data
  const queue = (await req(`/api/v1/services/${SERVICE_ID}/queues`, {
    method: 'POST',
    token: admin.token,
  })).data
  console.log(`Queue ${queue.id} status=${queue.status} rev=${queue.revision}`)

  // Create 2 operators and assign to department
  const op1 = await registerOrLogin('rehearsal-op1@synthetic.local', 'RehearsalPass123!', 'Rehearsal Op 1')
  const op2 = await registerOrLogin('rehearsal-op2@synthetic.local', 'RehearsalPass123!', 'Rehearsal Op 2')
  for (const op of [op1, op2]) {
    if (!op.user.assignments.some((a) => a.role === 'OPERATOR' && a.departmentId === svc.departmentId)) {
      await req('/api/v1/staff-assignments', {
        method: 'POST',
        token: admin.token,
        body: { userId: op.user.id, departmentId: svc.departmentId, role: 'OPERATOR' },
      })
    }
  }

  // Open counters
  const counters = (await req('/api/v1/me/counters', { token: admin.token })).data
    .filter((c) => c.serviceId === SERVICE_ID)
    .slice(0, 2)
  if (counters.length < 2) throw new Error('Need at least 2 counters for rehearsal.')

  await req(`/api/v1/counters/${counters[0].id}`, {
    method: 'PATCH',
    token: op1.token,
    body: { open: true },
  })
  await req(`/api/v1/counters/${counters[1].id}`, {
    method: 'PATCH',
    token: op2.token,
    body: { open: true },
  })

  // 20 synthetic visitors join concurrently
  const visitors = await Promise.all(
    Array.from({ length: VISITOR_COUNT }, (_, i) =>
      registerOrLogin(
        `rehearsal-v${String(i + 1).padStart(2, '0')}@synthetic.local`,
        'RehearsalPass123!',
        `Synthetic Visitor ${i + 1}`
      )
    )
  )

  const joins = await Promise.all(
    visitors.map((v, i) =>
      req(`/api/v1/queues/${queue.id}/tickets`, {
        method: 'POST',
        token: v.token,
        idemKey: `rehearsal-join-${Date.now()}-${i}`,
        body: { confirm: true },
      })
    )
  )
  console.log(`Joined ${joins.length} visitors.`)

  // Two operators drain queue concurrently, recording call-to-board visibility latency
  const assigned = new Set()
  const duplicates = []
  const latenciesMs = []

  async function drain(op, counter) {
    let i = 0
    while (true) {
      const start = Date.now()
      const called = await req(`/api/v1/counters/${counter.id}/call-next`, {
        method: 'POST',
        token: op.token,
        idemKey: `rehearsal-call-${counter.id}-${Date.now()}-${i++}`,
      })
      if (called.status === 204 || !called.data) break
      const ticket = called.data
      const board = (await req(`/api/v1/queues/${queue.id}/board`)).data
      const latency = Date.now() - start
      latenciesMs.push(latency)
      if (assigned.has(ticket.id)) {
        duplicates.push(ticket.code)
      }
      assigned.add(ticket.id)
      console.log(`${counter.name} called ${ticket.code} (board rev=${board.revision}, latency=${latency}ms)`)
      await req(`/api/v1/tickets/${ticket.id}/start`, { method: 'POST', token: op.token })
      await req(`/api/v1/tickets/${ticket.id}/complete`, { method: 'POST', token: op.token })
    }
  }

  await Promise.all([drain(op1, counters[0]), drain(op2, counters[1])])

  const maxLatency = latenciesMs.length ? Math.max(...latenciesMs) : 0
  const avgLatency = latenciesMs.length
    ? Math.round(latenciesMs.reduce((a, b) => a + b, 0) / latenciesMs.length)
    : 0

  console.log('--- Rehearsal Summary ---')
  console.log(`Served tickets: ${assigned.size}`)
  console.log(`Duplicate assignments: ${duplicates.length}`)
  console.log(`Avg call-to-board latency: ${avgLatency}ms (max: ${maxLatency}ms)`)
  if (duplicates.length > 0) process.exit(1)
}

main().catch((err) => {
  console.error(err)
  process.exit(1)
})
