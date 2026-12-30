export const pushSupported = () =>
  'serviceWorker' in navigator && 'PushManager' in window && 'Notification' in window

/** iPhones only allow push for a site opened from the Home Screen. */
export const needsHomeScreen = () =>
  /iPhone|iPad/.test(navigator.userAgent) && !window.matchMedia('(display-mode: standalone)').matches

export async function currentSubscription(): Promise<PushSubscription | null> {
  if (!pushSupported()) return null
  const registration = await navigator.serviceWorker.getRegistration()
  return (await registration?.pushManager.getSubscription()) ?? null
}

export async function subscribe(publicKey: string): Promise<PushSubscription> {
  await navigator.serviceWorker.register('/sw.js')
  const registration = await navigator.serviceWorker.ready
  const options = { userVisibleOnly: true, applicationServerKey: publicKey }
  try {
    return await registration.pushManager.subscribe(options)
  } catch (err) {
    // The server's key changed since this browser subscribed: start again with the new key.
    const old = await registration.pushManager.getSubscription()
    if (!old) throw err
    await old.unsubscribe()
    return registration.pushManager.subscribe(options)
  }
}

/** A notification from the open page. Never throws: Android browsers refuse `new Notification()`. */
export async function notifyFromPage(title: string, body: string): Promise<void> {
  if (!('Notification' in window) || Notification.permission !== 'granted') return
  try {
    const registration = await navigator.serviceWorker?.getRegistration()
    if (registration) await registration.showNotification(title, { body, tag: window.location.href })
    else new Notification(title, { body })
  } catch {
    // The alert on the page itself is always shown.
  }
}
