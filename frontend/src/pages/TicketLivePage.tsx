import { useCallback, useEffect, useRef, useState } from 'react'
import { Link, useNavigate, useParams } from 'react-router-dom'
import { ApiClientError, apiFetch, apiFetchWithRetry } from '../api'
import { useAuth } from '../auth'
import { AlertsPanel } from '../components/AlertsPanel'
import { StatusBadge } from '../components/StatusBadge'
import { notifyFromPage } from '../push'
import { minutesAndSeconds } from '../time'
import type { TicketResponse } from '../types'
import { useLiveQueue } from '../useLiveQueue'
import { useSecondsLeft } from '../useSecondsLeft'

export function TicketLivePage() {
  const { id } = useParams<{ id: string }>()
  const { user, token } = useAuth()
  const navigate = useNavigate()

  const [ticket, setTicket] = useState<TicketResponse | null>(null)
  const [loading, setLoading] = useState(true)
  const [error, setError] = useState<string | null>(null)
  const [actionError, setActionError] = useState<string | null>(null)
  const [busy, setBusy] = useState(false)
  const [cancelConfirming, setCancelConfirming] = useState(false)
  const [returnPromptShown, setReturnPromptShown] = useState(false)
  const [rating, setRating] = useState<number>(5)
  const [comment, setComment] = useState('')
  const [feedbackSent, setFeedbackSent] = useState(false)
  const alertedEntryRef = useRef<string | null>(null)
  const alertedCallRef = useRef<string | null>(null)
  // True when the server alerts this device itself, so the page must not repeat it.
  const deviceAlertsRef = useRef(false)
  const onDeviceAlerts = useCallback((on: boolean) => {
    deviceAlertsRef.current = on
  }, [])

  useEffect(() => {
    if (!user) {
      navigate('/login', { state: { from: `/tickets/${id}` }, replace: true })
    }
  }, [user, id, navigate])

  const load = useCallback(async () => {
    if (!id || !token) return false
    try {
      const data = await apiFetchWithRetry<TicketResponse>(`/api/v1/tickets/${id}`)
      setTicket((prev) => (prev?.id === data.id && data.queueRevision < prev.queueRevision ? prev : data))
      setError(null)
      if (data.feedbackRating != null) setFeedbackSent(true)

      // Trigger one-time return prompt when <= 2 ahead per entry into the queue
      const entryKey = `${data.id}:${data.enteredAt}`
      if (
        data.status === 'WAITING' &&
        data.peopleAhead !== null &&
        data.peopleAhead <= 2 &&
        alertedEntryRef.current !== entryKey
      ) {
        alertedEntryRef.current = entryKey
        setReturnPromptShown(true)
        if (!deviceAlertsRef.current) {
          void notifyFromPage(`${data.code}: almost your turn`, 'Two or fewer people are ahead of you. Please head back.')
        }
      }
      const callKey = `${data.id}:${data.calledAt}`
      if (data.status === 'CALLED' && alertedCallRef.current !== callKey) {
        alertedCallRef.current = callKey
        if (!deviceAlertsRef.current) {
          void notifyFromPage(`${data.code}: it is your turn`, `Please go to ${data.counterName ?? 'the counter'} now.`)
        }
      }
      return true
    } catch (err) {
      setError(err instanceof ApiClientError ? err.message : 'Unable to load ticket.')
      return false
    } finally {
      setLoading(false)
    }
  }, [id, token])

  useEffect(() => {
    void load()
  }, [load])

  const { connected, lastUpdated } = useLiveQueue({
    queueId: ticket?.queueId ?? null,
    token,
    subscribePrivate: true,
    currentRevision: ticket?.queueRevision ?? 0,
    onRefreshNeeded: load,
  })

  const secondsLeft = useSecondsLeft(
    ticket?.status === 'CALLED' ? ticket.missDeadlineAt : null,
    ticket?.serverTime ?? null
  )

  const handleCancel = async () => {
    if (!ticket) return
    setBusy(true)
    setActionError(null)
    try {
      const updated = await apiFetch<TicketResponse>(`/api/v1/tickets/${ticket.id}/cancel`, {
        method: 'POST',
      })
      setTicket(updated)
    } catch (err) {
      setActionError(err instanceof ApiClientError ? err.message : 'Could not cancel ticket.')
    } finally {
      setBusy(false)
    }
  }

  const handleFeedback = async (e: React.FormEvent) => {
    e.preventDefault()
    if (!ticket) return
    setBusy(true)
    setActionError(null)
    try {
      const updated = await apiFetch<TicketResponse>(`/api/v1/tickets/${ticket.id}/feedback`, {
        method: 'POST',
        body: JSON.stringify({ rating, comment: comment.trim() || null }),
      })
      setTicket(updated)
      setFeedbackSent(true)
    } catch (err) {
      setActionError(err instanceof ApiClientError ? err.message : 'Could not submit feedback.')
    } finally {
      setBusy(false)
    }
  }

  if (!user) return null
  if (loading) return <p role="status" className="text-slate-600">Loading your ticket…</p>
  if (!ticket) {
    return (
      <div role="alert" className="bg-red-50 border border-red-300 rounded-lg p-4 text-red-900">
        <p className="mb-3">{error || 'Ticket not found.'}</p>
        <button type="button" onClick={() => void load()} className="bg-red-700 text-white px-4 py-1.5 rounded text-sm cursor-pointer">
          Retry
        </button>
      </div>
    )
  }

  return (
    <section className="max-w-md mx-auto space-y-4">
      <div aria-live="polite" className="sr-only">
        Ticket {ticket.code}, status {ticket.status}
        {ticket.counterName ? `, counter ${ticket.counterName}` : ''}
        {ticket.peopleAhead !== null ? `, ${ticket.peopleAhead} ahead` : ''}
      </div>

      {returnPromptShown && ticket.status === 'WAITING' && (
        <div role="alert" className="bg-amber-50 border border-amber-400 text-amber-950 rounded-xl p-4 text-sm font-medium">
          Please start returning to the desk — you have 2 or fewer people ahead of you.
        </div>
      )}

      {ticket.status === 'CALLED' && (
        <div role="alert" className="bg-emerald-50 border-2 border-emerald-600 text-emerald-950 rounded-xl p-5 text-center space-y-1">
          <p className="text-sm font-semibold uppercase tracking-wide">Your turn!</p>
          <p className="text-2xl font-bold">Go to {ticket.counterName ?? 'assigned counter'}</p>
          {secondsLeft !== null && (
            <p className="text-sm font-mono">
              {secondsLeft > 0 ? `Time remaining: ${minutesAndSeconds(secondsLeft)}` : 'Your time is up. Go now, before the desk moves on.'}
            </p>
          )}
        </div>
      )}

      {ticket.status === 'MISSED' && (
        <div role="alert" className="bg-red-50 border border-red-300 text-red-950 rounded-xl p-4 text-sm">
          <p className="font-bold">You missed your turn.</p>
          <p>
            {ticket.recallCount === 0
              ? 'Speak to the desk. Staff can put you back in the queue once today.'
              : 'This ticket cannot be called again. You can take a new one while the queue is open.'}{' '}
            <Link to={`/services/${ticket.serviceId}`} className="underline">Go to {ticket.serviceName}</Link>
          </p>
        </div>
      )}

      <div className="bg-white border border-slate-200 rounded-xl p-6 shadow-xs text-center space-y-4">
        <div>
          <p className="text-xs font-semibold uppercase tracking-wide text-blue-800">{ticket.departmentName}</p>
          <p className="text-sm text-slate-600">{ticket.serviceName}</p>
        </div>

        <p className="text-5xl font-extrabold font-mono tracking-tight text-slate-900">{ticket.code}</p>

        <div className="flex justify-center">
          <StatusBadge status={ticket.status} />
        </div>

        <dl className="grid grid-cols-2 gap-4 pt-3 border-t border-slate-100 text-sm">
          <div>
            <dt className="text-slate-600">People ahead</dt>
            <dd className="text-xl font-bold text-slate-900">
              {ticket.status === 'WAITING' && ticket.peopleAhead !== null ? ticket.peopleAhead : '—'}
            </dd>
          </div>
          <div>
            <dt className="text-slate-600">Estimated wait</dt>
            <dd className="text-lg font-semibold text-slate-900">
              {ticket.status === 'WAITING' && connected && ticket.queueStatus !== 'PAUSED' && ticket.estimatedWaitLabel
                ? ticket.estimatedWaitLabel
                : '—'}
            </dd>
          </div>
          <div>
            <dt className="text-slate-600">Counter</dt>
            <dd className="font-semibold text-slate-900">{ticket.counterName ?? '—'}</dd>
          </div>
          <div>
            <dt className="text-slate-600">Last updated</dt>
            <dd className="font-mono text-xs text-slate-700 mt-1">{lastUpdated}</dd>
          </div>
        </dl>

        {!connected && (
          <p role="status" className="text-xs bg-amber-50 border border-amber-300 text-amber-950 rounded px-3 py-1.5">
            Disconnected — polling every 15s. Wait estimate hidden until reconnected.
          </p>
        )}

        {actionError && (
          <div role="alert" className="bg-red-50 border border-red-300 text-red-900 rounded-lg px-3 py-2 text-sm text-left">
            {actionError}
          </div>
        )}

        {(ticket.status === 'WAITING' || ticket.status === 'CALLED') && (
          <div className="space-y-2 pt-2">
            {cancelConfirming ? (
              <div className="bg-red-50 border border-red-300 rounded-lg p-4 space-y-3 text-left">
                <p className="text-sm font-medium text-red-950">Give up your place? You would go to the end of the queue if you join again.</p>
                <div className="flex gap-2">
                  <button
                    type="button"
                    disabled={busy}
                    onClick={() => void handleCancel()}
                    className="bg-red-700 hover:bg-red-800 disabled:opacity-50 text-white px-4 py-2 rounded-lg text-sm font-semibold cursor-pointer"
                  >
                    {busy ? 'Cancelling…' : 'Yes, cancel ticket'}
                  </button>
                  <button
                    type="button"
                    disabled={busy}
                    onClick={() => setCancelConfirming(false)}
                    className="border border-slate-300 bg-white px-4 py-2 rounded-lg text-sm cursor-pointer"
                  >
                    Keep my place
                  </button>
                </div>
              </div>
            ) : (
              <button
                type="button"
                onClick={() => setCancelConfirming(true)}
                className="w-full border border-red-300 text-red-800 hover:bg-red-50 font-medium py-2 rounded-lg text-sm cursor-pointer"
              >
                Cancel ticket
              </button>
            )}
          </div>
        )}

        {ticket.status === 'COMPLETED' && !feedbackSent && (
          <form onSubmit={handleFeedback} className="pt-4 border-t border-slate-200 text-left space-y-3">
            <h2 className="text-sm font-bold text-slate-900">Rate your visit (optional)</h2>
            <div className="flex gap-2">
              {[1, 2, 3, 4, 5].map((n) => (
                <button
                  key={n}
                  type="button"
                  onClick={() => setRating(n)}
                  aria-pressed={rating === n}
                  className={`flex-1 py-2 rounded-lg border text-sm font-semibold cursor-pointer ${
                    rating === n ? 'bg-blue-700 text-white border-blue-700' : 'bg-white text-slate-800 border-slate-300'
                  }`}
                >
                  {n}
                </button>
              ))}
            </div>
            <label htmlFor="feedback-comment" className="sr-only">Comment</label>
            <textarea
              id="feedback-comment"
              rows={2}
              maxLength={500}
              placeholder="Optional comment"
              value={comment}
              onChange={(e) => setComment(e.target.value)}
              className="w-full border border-slate-300 rounded-lg px-3 py-2 text-sm"
            />
            <button
              type="submit"
              disabled={busy}
              className="w-full bg-blue-700 hover:bg-blue-800 text-white font-semibold py-2 rounded-lg text-sm cursor-pointer"
            >
              Submit rating
            </button>
          </form>
        )}

        {feedbackSent && ticket.feedbackRating != null && (
          <p className="text-sm text-emerald-900 bg-emerald-50 border border-emerald-200 rounded-lg py-2">
            Thank you for rating your visit: {ticket.feedbackRating}/5
          </p>
        )}

        <div className="flex justify-between text-xs pt-2">
          <Link to={`/queues/${ticket.queueId}/board`} className="text-blue-800 hover:underline">
            Public board
          </Link>
          <Link to="/me/tickets" className="text-blue-800 hover:underline">
            My tickets
          </Link>
        </div>
      </div>

      {(ticket.status === 'WAITING' || ticket.status === 'CALLED') && <AlertsPanel onDeviceAlerts={onDeviceAlerts} />}
    </section>
  )
}
