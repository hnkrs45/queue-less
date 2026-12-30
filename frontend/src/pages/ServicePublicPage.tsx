import { useCallback, useEffect, useRef, useState } from 'react'
import { Link, useNavigate, useParams } from 'react-router-dom'
import { ApiClientError, apiFetch, apiFetchWithRetry, newIdempotencyKey } from '../api'
import { useAuth } from '../auth'
import { StatusBadge } from '../components/StatusBadge'
import type { ServicePublicResponse, TicketResponse } from '../types'
import { useLiveQueue } from '../useLiveQueue'

export function ServicePublicPage() {
  const { id } = useParams<{ id: string }>()
  const { user } = useAuth()
  const navigate = useNavigate()

  const [service, setService] = useState<ServicePublicResponse | null>(null)
  const [loading, setLoading] = useState(true)
  const [error, setError] = useState<string | null>(null)
  const [joinError, setJoinError] = useState<string | null>(null)
  const [confirming, setConfirming] = useState(false)
  const [joining, setJoining] = useState(false)

  // One idempotency key per join intent, reused only if retrying that same intent
  const joinKeyRef = useRef<string | null>(null)

  const load = useCallback(async () => {
    if (!id) return false
    try {
      const data = await apiFetchWithRetry<ServicePublicResponse>(`/api/v1/services/${id}`)
      setService(data)
      setError(null)
      return true
    } catch (err) {
      setError(err instanceof ApiClientError ? err.message : 'Unable to load service status.')
      return false
    } finally {
      setLoading(false)
    }
  }, [id])

  useEffect(() => {
    void load()
  }, [load])

  const { connected, lastUpdated } = useLiveQueue({
    queueId: service?.todayQueue?.id ?? null,
    currentRevision: service?.todayQueue?.revision ?? 0,
    onRefreshNeeded: load,
  })

  const handleJoin = async () => {
    if (!service?.todayQueue) return
    if (!user) {
      navigate('/login', { state: { from: `/services/${service.id}` } })
      return
    }
    setJoining(true)
    setJoinError(null)
    if (!joinKeyRef.current) {
      joinKeyRef.current = newIdempotencyKey()
    }
    try {
      const ticket = await apiFetch<TicketResponse>(`/api/v1/queues/${service.todayQueue.id}/tickets`, {
        method: 'POST',
        idempotencyKey: joinKeyRef.current,
        body: JSON.stringify({ confirm: true }),
      })
      joinKeyRef.current = null
      navigate(`/tickets/${ticket.id}`)
    } catch (err) {
      if (err instanceof ApiClientError) {
        setJoinError(err.message)
        // Only reset key on definitive client rejection (4xx), never on network failure
        if (err.status >= 400 && err.status < 500) {
          joinKeyRef.current = null
        }
      } else {
        setJoinError('Network error. Tap confirm again to retry safely.')
      }
    } finally {
      setJoining(false)
    }
  }

  if (loading) return <p role="status" className="text-slate-600">Loading service…</p>
  if (!service) {
    return (
      <div role="alert" className="bg-red-50 border border-red-300 rounded-lg p-4 text-red-900">
        <p className="mb-3">{error || 'Service not found.'}</p>
        <button type="button" onClick={() => void load()} className="bg-red-700 text-white px-4 py-1.5 rounded text-sm cursor-pointer">
          Retry
        </button>
      </div>
    )
  }

  // Until staff finish an earlier day, the server still returns that day's queue. Nobody can join it.
  const q = service.todayQueue?.localDate === service.currentLocalDate ? service.todayQueue : null
  const canJoin = Boolean(
    q && q.status === 'OPEN' && service.withinOperatingHours && q.issuedCount < q.dailyCapacity
  )

  return (
    <section className="max-w-xl mx-auto space-y-5">
      <div className="bg-white border border-slate-200 rounded-xl p-6 shadow-xs">
        <p className="text-xs font-semibold uppercase tracking-wide text-blue-800">{service.departmentName}</p>
        <h1 className="text-2xl font-bold text-slate-900 mt-1">{service.name}</h1>

        <dl className="grid grid-cols-2 gap-4 mt-5 text-sm">
          <div>
            <dt className="text-slate-600">Operating hours</dt>
            <dd className="font-semibold text-slate-900">
              {service.openingTime.slice(0, 5)}–{service.closingTime.slice(0, 5)} IST
            </dd>
          </div>
          <div>
            <dt className="text-slate-600">Queue status</dt>
            <dd className="mt-0.5">
              {q ? <StatusBadge status={q.status} /> : <span className="font-medium text-slate-700">Not opened today</span>}
            </dd>
          </div>
          <div>
            <dt className="text-slate-600">Waiting now</dt>
            <dd className="text-2xl font-bold text-slate-900">{q ? service.waitingCount : 0}</dd>
          </div>
          <div>
            <dt className="text-slate-600">Estimated wait</dt>
            <dd className="text-lg font-semibold text-slate-900">
              {!connected || !q || q.status === 'PAUSED' || !service.estimatedWaitLabel
                ? '—'
                : service.estimatedWaitLabel}
            </dd>
          </div>
        </dl>

        {q?.status === 'PAUSED' && q.pauseReason && (
          <div role="status" className="mt-4 bg-amber-50 border border-amber-300 text-amber-950 rounded-lg px-3 py-2 text-sm">
            Paused: {q.pauseReason}
          </div>
        )}

        <p className="text-xs text-slate-600 mt-4">
          {connected ? 'Live updates connected' : `Disconnected — polling every 15s · Last updated ${lastUpdated}`}
        </p>

        {joinError && (
          <div role="alert" className="mt-4 bg-red-50 border border-red-300 text-red-900 rounded-lg px-3 py-2 text-sm">
            {joinError}
          </div>
        )}

        <div className="mt-6 space-y-3">
          {canJoin && !confirming && (
            <button
              type="button"
              onClick={() => {
                if (!user) {
                  navigate('/login', { state: { from: `/services/${service.id}` } })
                  return
                }
                setConfirming(true)
              }}
              className="w-full bg-blue-700 hover:bg-blue-800 text-white font-semibold py-3 rounded-lg cursor-pointer"
            >
              Join Queue
            </button>
          )}

          {confirming && (
            <div className="border border-blue-200 bg-blue-50 rounded-lg p-4 space-y-3">
              <p className="text-sm text-blue-950 font-medium">
                Confirm joining {service.name}? You will receive the next ticket number for today.
              </p>
              <div className="flex gap-2">
                <button
                  type="button"
                  disabled={joining}
                  onClick={() => void handleJoin()}
                  className="flex-1 bg-blue-700 hover:bg-blue-800 disabled:bg-blue-300 text-white font-semibold py-2 rounded-lg text-sm cursor-pointer"
                >
                  {joining ? 'Joining…' : 'Confirm join'}
                </button>
                <button
                  type="button"
                  disabled={joining}
                  onClick={() => setConfirming(false)}
                  className="px-4 py-2 border border-slate-300 bg-white rounded-lg text-sm cursor-pointer"
                >
                  Cancel
                </button>
              </div>
            </div>
          )}

          {!canJoin && (
            <p className="text-sm text-slate-700 bg-slate-100 rounded-lg px-3 py-2">
              {!q
                ? 'Today’s queue has not been opened by staff yet.'
                : q.status === 'PAUSED'
                  ? 'Queue is currently paused and not accepting new joins.'
                  : q.status !== 'OPEN'
                    ? `Queue is ${q.status.toLowerCase()} and not accepting new joins.`
                    : !service.withinOperatingHours
                      ? 'Queue is currently outside operating hours.'
                      : 'Daily ticket limit has been reached.'}
            </p>
          )}

          {q && (
            <Link
              to={`/queues/${q.id}/board`}
              className="block text-center text-sm font-medium text-blue-800 hover:underline py-1"
            >
              View public queue board →
            </Link>
          )}
        </div>
      </div>
    </section>
  )
}
