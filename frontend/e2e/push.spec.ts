import { expect, test } from '@playwright/test'

test('a phone notification appears from the background worker', async ({ page, context, baseURL }) => {
  await context.grantPermissions(['notifications'], { origin: baseURL })
  await page.goto('/')
  const cdp = await context.newCDPSession(page)
  let registrationId = ''
  cdp.on('ServiceWorker.workerRegistrationUpdated', ({ registrations }) => {
    registrationId = registrations[0]?.registrationId ?? registrationId
  })
  await cdp.send('ServiceWorker.enable')
  await page.evaluate(async () => {
    await navigator.serviceWorker.register('/sw.js')
    const { active } = await navigator.serviceWorker.ready
    if (active && active.state !== 'activated') {
      await new Promise((done) => active.addEventListener('statechange', done, { once: true }))
    }
  })
  await expect.poll(() => registrationId).not.toBe('')
  await cdp.send('ServiceWorker.deliverPushMessage', {
    origin: baseURL!,
    registrationId,
    data: JSON.stringify({ title: 'DOC-001: it is your turn', body: 'Go to Counter 1.', url: page.url() }),
  })
  await expect
    .poll(() =>
      page.evaluate(async () => {
        const shown = await (await navigator.serviceWorker.ready).getNotifications()
        return shown.map((n) => `${n.title} ${n.body}`)
      })
    )
    .toEqual(['DOC-001: it is your turn Go to Counter 1.'])
})
