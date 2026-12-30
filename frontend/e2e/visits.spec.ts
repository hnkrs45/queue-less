import { expect, test, type WebSocketRoute } from '@playwright/test'
import { createServer } from 'node:http'
import { ADMIN, MAIL_PORT } from '../playwright.config'
import { api, desk, expectAccessible, expectNoSidewaysScroll, joinFromLink, openDay, person, signIn } from './support'

test('full visit: join, called, served, rated', async ({ page, browser }) => {
  const day = await openDay()
  const visitor = await person('Visitor')
  await joinFromLink(page, day.service.id, visitor.email)
  await expect(page.getByText('DOC-001', { exact: true })).toBeVisible()
  await expect(page.getByText('less than a minute')).toBeVisible()
  await expect(page.getByText('you have 2 or fewer people ahead')).toBeVisible()
  await expectAccessible(page)
  await expectNoSidewaysScroll(page)

  const staff = await desk(browser, day.operator.email, day.service.name)
  await staff.getByRole('button', { name: 'Call next' }).dblclick() // a double click must call one visitor only
  const called = Date.now()
  await expect(page.getByText('Go to Counter 1')).toBeVisible({ timeout: 5000 })
  console.log(`    call visible after ${Date.now() - called} ms`)
  await expect(page.getByText(/Time remaining: [23]:/)).toBeVisible()
  await expect(staff.getByRole('button', { name: /Mark missed \(in/ })).toBeDisabled()
  await expectAccessible(page)
  await expectAccessible(staff)

  await staff.getByRole('button', { name: 'Start service' }).click()
  await staff.getByRole('button', { name: 'Complete visit' }).click()
  await page.getByRole('button', { name: '4', exact: true }).click()
  await page.getByRole('button', { name: 'Submit rating' }).click()
  await expect(page.getByText('Thank you for rating your visit: 4/5')).toBeVisible()
  await staff.context().close()
})

test('missed turn: marked after the grace period, then recalled', async ({ page, browser }) => {
  const day = await openDay(2)
  const visitor = await person('Visitor')
  await joinFromLink(page, day.service.id, visitor.email)
  const staff = await desk(browser, day.operator.email, day.service.name)
  await staff.getByRole('button', { name: 'Call next' }).click()
  await staff.getByRole('button', { name: 'Mark missed', exact: true }).click()
  await staff.getByLabel('Reason (required)').fill('No response')
  await staff.getByRole('button', { name: 'Confirm miss' }).click()
  await expect(page.getByText('You missed your turn.')).toBeVisible()
  await expectAccessible(page)
  await staff.getByRole('button', { name: 'Recall to tail' }).click()
  await expect(page.getByText('You missed your turn.')).toBeHidden()
  await expect(page.getByText('you have 2 or fewer people ahead')).toBeVisible()
  await staff.context().close()
})

test('cancellation needs a second tap and shows at the desk', async ({ page, browser }) => {
  const day = await openDay()
  const visitor = await person('Visitor')
  await joinFromLink(page, day.service.id, visitor.email)
  const staff = await desk(browser, day.operator.email, day.service.name)
  await expect(staff.getByText('Waiting: 1')).toBeVisible()
  await page.getByRole('button', { name: 'Cancel ticket' }).click()
  await page.getByRole('button', { name: 'Yes, cancel ticket' }).click()
  await expect(page.getByText('Cancelled', { exact: true })).toBeVisible()
  await expect(staff.getByText('Waiting: 0')).toBeVisible() // live, without Refresh
  await staff.context().close()
})

test('lost connection: the ticket stays, polling takes over, then live updates return', async ({ page }) => {
  test.setTimeout(90_000) // waits out two real 15 second polls
  let down = false
  const sockets: WebSocketRoute[] = []
  await page.routeWebSocket(/\/ws$/, (ws) => {
    if (down) return void ws.close()
    ws.connectToServer()
    sockets.push(ws)
  })
  const day = await openDay()
  const visitor = await person('Visitor')
  await joinFromLink(page, day.service.id, visitor.email)
  await expect(page.getByText('less than a minute')).toBeVisible()

  down = true
  await page.route('**/api/v1/tickets/*', (route) => route.abort())
  for (const ws of sockets) await ws.close()
  await expect(page.getByText(/Disconnected — polling every 15s/)).toBeVisible()
  await expect(page.getByText('less than a minute')).toBeHidden()
  await page.waitForTimeout(17_000) // one failed poll
  await expect(page.getByText('DOC-001', { exact: true })).toBeVisible()

  await page.unroute('**/api/v1/tickets/*')
  await api(`/counters/${day.counter.id}/call-next`, day.operator.token, 'POST')
  await expect(page.getByText('Go to Counter 1')).toBeVisible({ timeout: 17_000 }) // by polling alone
  await expect(page.getByText(/Disconnected — polling/)).toBeVisible()
  down = false
  await expect(page.getByText(/Disconnected — polling/)).toBeHidden({ timeout: 10_000 })
})

test('email alerts: confirmed by code, then sent when called', async ({ page }) => {
  const mails: { to: { email: string }[]; subject: string; textContent: string }[] = []
  const inbox = createServer((req, res) => {
    let body = ''
    req.on('data', (chunk) => (body += chunk))
    req.on('end', () => {
      mails.push(JSON.parse(body))
      res.writeHead(201).end()
    })
  })
  await new Promise<void>((ready) => inbox.listen(MAIL_PORT, '127.0.0.1', ready))
  try {
    const day = await openDay()
    const visitor = await person('Visitor')
    await joinFromLink(page, day.service.id, visitor.email)
    await page.getByRole('button', { name: `Email me at ${visitor.email}` }).click()
    await expect.poll(() => mails.length).toBe(1)
    await page.getByLabel(/Code sent to/).fill('12')
    await page.getByLabel(/Code sent to/).fill(mails[0].subject.match(/\d{6}/)![0])
    await expectAccessible(page)
    await expectNoSidewaysScroll(page)
    await page.getByRole('button', { name: 'Confirm', exact: true }).click()
    await expect(page.getByRole('button', { name: 'Turn off email alerts' })).toBeVisible()

    await api(`/counters/${day.counter.id}/call-next`, day.operator.token, 'POST')
    await expect.poll(() => mails.at(-1)?.subject).toBe('DOC-001: it is your turn')
    expect(mails.at(-1)!.to[0].email).toBe(visitor.email)
    expect(mails.at(-1)!.textContent).toContain('Go to Counter 1')
    expect(mails.at(-1)!.textContent).toContain(page.url())
  } finally {
    inbox.close()
  }
})

test('refreshing the ticket page asks for sign-in and returns to the ticket', async ({ page }) => {
  const day = await openDay()
  const visitor = await person('Visitor')
  await joinFromLink(page, day.service.id, visitor.email)
  const ticket = page.url()
  await page.reload()
  await expect(page).toHaveURL(/\/login/)
  await signIn(page, visitor.email)
  await expect(page).toHaveURL(ticket)
  await expect(page.getByText('DOC-001', { exact: true })).toBeVisible()
  expect(await page.evaluate(() => JSON.stringify([{ ...localStorage }, { ...sessionStorage }]))).not.toContain('eyJ')
})

test('session expiry: a warning five minutes before, then sign-in returns to the ticket', async ({ page }) => {
  await page.clock.install()
  const day = await openDay()
  const visitor = await person('Visitor')
  await joinFromLink(page, day.service.id, visitor.email)
  const ticket = page.url()
  await expect(page.getByRole('link', { name: 'Sign in again' })).toBeHidden()
  await page.clock.fastForward('56:00')
  await expect(page.getByRole('link', { name: 'Sign in again' })).toBeVisible()
  await page.clock.fastForward('05:00')
  await expect(page).toHaveURL(/\/login/)
  await signIn(page, visitor.email)
  await expect(page).toHaveURL(ticket)
})

test('administrator sets up a service, runs the day and reads the report', async ({ page }) => {
  await page.setViewportSize({ width: 1280, height: 900 })
  const operator = await person('Newcomer')
  await page.goto('/admin')
  await signIn(page, ADMIN.email, ADMIN.password)
  await expect(page.getByRole('heading', { name: 'Admin Console' })).toBeVisible()
  await expect(page.getByRole('heading', { name: 'Service settings' })).toBeVisible()

  const name = `Library ${Date.now()}`
  await page.getByRole('button', { name: 'New service' }).click()
  await page.getByLabel('Service name').fill(name)
  await page.getByLabel('Ticket prefix').fill('LIB')
  await page.getByRole('button', { name: 'Create service' }).click()
  await expect(page.getByText('Service created.')).toBeVisible()
  await page.getByLabel('Selected Service').selectOption({ label: `${name} (LIB) — Examination Department` })
  await page.getByLabel('Tickets per day').fill('25')
  await page.getByLabel('Opens').fill('08:30')
  await page.getByRole('button', { name: 'Save settings' }).click()
  await expect(page.getByText('They apply from the next opening.')).toBeVisible()
  await page.getByLabel('New counter name').fill('Desk A')
  await page.getByRole('button', { name: 'Add counter' }).click()
  await expect(page.getByText('Counter added.')).toBeVisible()

  await page.getByLabel('Person').selectOption(operator.id)
  await page.getByRole('button', { name: 'Add staff member' }).click()
  await expect(page.getByText('Staff member added.')).toBeVisible()

  await page.getByRole('button', { name: 'Open today’s queue' }).click()
  await expect(page.getByText('Issued: 0/25')).toBeVisible()
  await page.getByLabel('Pause reason (required)').fill('Printer jam')
  await page.getByRole('button', { name: 'Pause', exact: true }).click()
  await expect(page.getByRole('cell', { name: 'Printer jam' })).toBeVisible()
  await page.getByRole('button', { name: 'Close queue' }).click()
  await page.getByRole('button', { name: 'Finalize day' }).click()
  await page.getByRole('button', { name: 'Confirm finalize' }).click()
  await expect(page.getByText('Queue finalized.')).toBeVisible()
  await page.getByRole('button', { name: 'Run report' }).click()
  await expect(page.getByText('Completed visits by counter')).toBeVisible()
  await expect(page.locator('dd', { hasText: '—' })).toHaveCount(3) // no visits: no averages, not zero
  await expectAccessible(page)
})

test('public pages: board, printable QR page and unknown address', async ({ page }) => {
  const day = await openDay()
  await page.goto(`/queues/${day.queue.id}/board`)
  await expect(page.getByText('No tickets currently waiting.')).toBeVisible()
  const visitor = await person('Visitor')
  await api(`/queues/${day.queue.id}/tickets`, visitor.token, 'POST', { confirm: true })
  await expect(page.getByText('DOC-001')).toBeVisible()
  await expectAccessible(page)
  await expectNoSidewaysScroll(page)
  await page.goto(`/admin/services/${day.service.id}/qr`)
  await expect(page.getByRole('link', { name: new RegExp(`/services/${day.service.id}`) })).toBeVisible()
  await expect.poll(() => page.getByRole('img', { name: /QR code/ }).evaluate((i: HTMLImageElement) => i.naturalWidth)).toBeGreaterThan(100)
  await page.goto('/no-such-page')
  await expect(page.getByRole('heading', { name: 'Page not found' })).toBeVisible()
})
