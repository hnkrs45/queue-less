import React, { useCallback, useEffect, useState } from 'react'
import { ApiClientError, apiFetch, apiFetchWithRetry } from '../api'
import { currentSubscription, needsHomeScreen, pushSupported, subscribe } from '../push'
import type { AlertSettings } from '../types'

const button =
  'w-full border border-blue-300 bg-blue-50 text-blue-900 hover:bg-blue-100 disabled:opacity-50 font-medium py-2 px-3 rounded-lg text-sm cursor-pointer'

/** Lets a visitor choose to be told by email or on this device when their turn is near. */
export function AlertsPanel({ onDeviceAlerts }: { onDeviceAlerts: (on: boolean) => void }) {
  const [settings, setSettings] = useState<AlertSettings | null>(null)
  const [endpoint, setEndpoint] = useState<string | null>(null)
  const [permission, setPermission] = useState(() => ('Notification' in window ? Notification.permission : 'denied'))
  const [codeSent, setCodeSent] = useState(false)
  const [code, setCode] = useState('')
  const [busy, setBusy] = useState(false)
  const [message, setMessage] = useState<string | null>(null)
  const [error, setError] = useState<string | null>(null)

  const load = useCallback(async () => {
    try {
      const data = await apiFetchWithRetry<AlertSettings>('/api/v1/me/alerts')
      const existing = data.pushAvailable ? await currentSubscription() : null
      if (existing && Notification.permission === 'granted') {
        // Tell the server again: this browser may have been used by someone else, or been forgotten.
        setSettings(await addDevice(existing))
        setEndpoint(existing.endpoint)
      } else {
        setSettings(data)
      }
    } catch {
      // Alerts are an extra. The live page keeps working without them.
    }
  }, [])

  useEffect(() => {
    void load()
  }, [load])

  useEffect(() => onDeviceAlerts(endpoint !== null), [endpoint, onDeviceAlerts])

  const run = async (action: () => Promise<void>) => {
    setBusy(true)
    setError(null)
    setMessage(null)
    try {
      await action()
    } catch (err) {
      setError(err instanceof ApiClientError ? err.message : 'That did not work. Please try again.')
    } finally {
      setBusy(false)
    }
  }

  const turnOnDevice = () =>
    run(async () => {
      const result = await Notification.requestPermission()
      setPermission(result)
      if (result !== 'granted') {
        setMessage('Notifications are blocked. This page still shows every change.')
        return
      }
      if (settings?.pushAvailable && settings.pushPublicKey && pushSupported()) {
        const subscription = await subscribe(settings.pushPublicKey)
        setSettings(await addDevice(subscription))
        setEndpoint(subscription.endpoint)
        setMessage('This device will be alerted, even with the page closed.')
      } else {
        setMessage('This device will be alerted while this page stays open.')
      }
    })

  const turnOffDevice = () =>
    run(async () => {
      if (!endpoint) return
      setSettings(
        await apiFetch<AlertSettings>('/api/v1/me/alerts/push/remove', {
          method: 'POST',
          body: JSON.stringify({ endpoint }),
        })
      )
      await (await currentSubscription())?.unsubscribe()
      setEndpoint(null)
      setMessage('Alerts are off on this device.')
    })

  const sendCode = () =>
    run(async () => {
      await apiFetch('/api/v1/me/alerts/email/code', { method: 'POST' })
      setCodeSent(true)
      setMessage('We sent a 6-digit code. Check your spam folder if it does not arrive.')
    })

  const confirmCode = (event: React.FormEvent) => {
    event.preventDefault()
    void run(async () => {
      setSettings(
        await apiFetch<AlertSettings>('/api/v1/me/alerts/email/confirm', {
          method: 'POST',
          body: JSON.stringify({ code: code.trim() }),
        })
      )
      setCodeSent(false)
      setCode('')
      setMessage('Email alerts are on.')
    })
  }

  const setEmail = (emailEnabled: boolean) =>
    run(async () => {
      setSettings(
        await apiFetch<AlertSettings>('/api/v1/me/alerts', {
          method: 'PATCH',
          body: JSON.stringify({ emailEnabled }),
        })
      )
      setMessage(emailEnabled ? 'Email alerts are on.' : 'Email alerts are off.')
    })

  const homeScreenFirst = Boolean(settings?.pushAvailable) && needsHomeScreen()
  const canAskDevice = 'Notification' in window && permission !== 'denied' && !homeScreenFirst
  const deviceOn = endpoint !== null || (permission === 'granted' && !settings?.pushAvailable)
  if (!settings || (!settings.emailAvailable && !canAskDevice && !homeScreenFirst)) return null

  return (
    <section aria-labelledby="alerts-heading" className="bg-white border border-slate-200 rounded-xl p-5 shadow-xs space-y-3">
      <div>
        <h2 id="alerts-heading" className="text-base font-bold text-slate-900">Get told when to come back</h2>
        <p className="text-sm text-slate-600">We alert you when two or fewer people are ahead, and when you are called.</p>
      </div>

      {canAskDevice && !deviceOn && (
        <button type="button" disabled={busy} onClick={() => void turnOnDevice()} className={button}>
          Alert me on this device
        </button>
      )}
      {endpoint && (
        <button type="button" disabled={busy} onClick={() => void turnOffDevice()} className={button}>
          Turn off alerts on this device
        </button>
      )}
      {homeScreenFirst && (
        <p className="text-sm text-slate-700">
          For alerts on iPhone, tap Share, choose Add to Home Screen, then open QueueLess from there.
        </p>
      )}

      {settings.emailAvailable && settings.emailVerified && (
        <button type="button" disabled={busy} onClick={() => void setEmail(!settings.emailEnabled)} className={button}>
          {settings.emailEnabled ? 'Turn off email alerts' : 'Turn on email alerts'}
        </button>
      )}
      {settings.emailAvailable && !settings.emailVerified && !codeSent && (
        <button type="button" disabled={busy} onClick={() => void sendCode()} className={`${button} break-words`}>
          Email me at {settings.email}
        </button>
      )}
      {settings.emailAvailable && !settings.emailVerified && codeSent && (
        <form onSubmit={confirmCode} className="space-y-2">
          <label htmlFor="alert-code" className="block text-sm font-medium text-slate-800">
            Code sent to {settings.email}
          </label>
          <div className="flex gap-2">
            <input
              id="alert-code"
              inputMode="numeric"
              autoComplete="one-time-code"
              pattern="[0-9]{6}"
              maxLength={6}
              required
              value={code}
              onChange={(e) => setCode(e.target.value)}
              className="min-w-0 flex-1 rounded-lg border border-slate-300 px-3 py-2 font-mono text-lg bg-white"
            />
            <button type="submit" disabled={busy} className="bg-blue-700 hover:bg-blue-800 disabled:opacity-50 text-white px-4 rounded-lg text-sm font-semibold cursor-pointer">
              Confirm
            </button>
          </div>
          <button type="button" disabled={busy} onClick={() => void sendCode()} className="text-sm text-blue-800 underline cursor-pointer">
            Send a new code
          </button>
        </form>
      )}

      {message && <p role="status" className="text-sm text-emerald-900">{message}</p>}
      {error && <p role="alert" className="text-sm text-red-800">{error}</p>}
    </section>
  )
}

function addDevice(subscription: PushSubscription): Promise<AlertSettings> {
  const { endpoint, keys } = subscription.toJSON()
  return apiFetch<AlertSettings>('/api/v1/me/alerts/push', {
    method: 'POST',
    body: JSON.stringify({ endpoint, keys: { p256dh: keys?.p256dh, auth: keys?.auth } }),
  })
}
