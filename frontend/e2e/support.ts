import AxeBuilder from '@axe-core/playwright'
import { expect, type Browser, type Page } from '@playwright/test'
import { randomUUID } from 'node:crypto'
import { ADMIN, API } from '../playwright.config'

export const PASSWORD = 'Password123!'
let serial = 0

export async function api<T = any>(path: string, token?: string, method = 'GET', body?: unknown): Promise<T> {
  const res = await fetch(`${API}/api/v1${path}`, {
    method,
    headers: {
      'Content-Type': 'application/json',
      'Idempotency-Key': randomUUID(),
      ...(token ? { Authorization: `Bearer ${token}` } : {}),
    },
    body: body === undefined ? undefined : JSON.stringify(body),
  })
  const text = await res.text()
  if (!res.ok) throw new Error(`${method} ${path}: ${res.status} ${text}`)
  return text ? JSON.parse(text) : undefined
}

export async function person(name: string) {
  const email = `${name.toLowerCase()}-${++serial}-${Date.now()}@e2e.local`
  const auth = await api('/auth/register', undefined, 'POST', { email, password: PASSWORD, displayName: name })
  return { id: auth.user.id as string, token: auth.token as string, email, name }
}

/** A service of its own for each test: open all day, with a short grace period. */
export async function openDay(graceSeconds = 180) {
  const admin = (await api('/auth/login', undefined, 'POST', ADMIN)).token as string
  const [department] = await api('/departments', admin)
  const name = `Service ${++serial} ${Date.now()}`
  const service = await api('/services', admin, 'POST', {
    departmentId: department.id, name, prefix: 'DOC', openingTime: '00:00', closingTime: '23:59:59',
    dailyCapacity: 50, graceSeconds, defaultServiceMinutes: 3,
  })
  const counter = await api('/counters', admin, 'POST', { serviceId: service.id, name: 'Counter 1' })
  const operator = await person('Operator')
  await api('/staff-assignments', admin, 'POST', { userId: operator.id, departmentId: department.id, role: 'OPERATOR' })
  const queue = await api(`/services/${service.id}/queues`, admin, 'POST')
  await api(`/counters/${counter.id}`, operator.token, 'PATCH', { open: true })
  return { admin, service, counter, operator, queue, department }
}

export async function signIn(page: Page, email: string, password = PASSWORD) {
  await page.getByLabel('Email address').fill(email)
  await page.getByLabel('Password').fill(password)
  await page.locator('form').getByRole('button', { name: 'Sign in' }).click()
}

export async function joinFromLink(page: Page, serviceId: string, email: string) {
  await page.goto(`/services/${serviceId}`)
  await page.getByRole('button', { name: 'Join Queue' }).click()
  await signIn(page, email)
  await page.getByRole('button', { name: 'Join Queue' }).click()
  await page.getByRole('button', { name: 'Confirm join' }).click()
  await expect(page).toHaveURL(/\/tickets\//)
}

export async function desk(browser: Browser, email: string, counterService: string) {
  const context = await browser.newContext({ viewport: { width: 1280, height: 800 } })
  const page = await context.newPage()
  await page.goto('/desk')
  await signIn(page, email)
  await page.getByRole('button', { name: new RegExp(counterService) }).click()
  return page
}

export async function expectAccessible(page: Page) {
  const results = await new AxeBuilder({ page }).analyze()
  const serious = results.violations.filter((v) => v.impact === 'serious' || v.impact === 'critical')
  expect(serious, JSON.stringify(serious.map((v) => [v.id, v.nodes.map((n) => n.html)]), null, 2)).toEqual([])
}

export async function expectNoSidewaysScroll(page: Page) {
  expect(await page.evaluate(() => document.documentElement.scrollWidth - window.innerWidth)).toBeLessThanOrEqual(0)
}
