import { useCallback, useEffect, useRef, useState } from 'react'
import { useNavigate } from 'react-router-dom'
import { ApiClientError, apiFetch, apiFetchWithRetry, newIdempotencyKey } from '../api'
import { useAuth } from '../auth'
import { StatusBadge } from '../components/StatusBadge'
import { minutesAndSeconds } from '../time'
import type { DeskCounterView } from '../types'
import { useLiveQueue } from '../useLiveQueue'
import { useSecondsLeft } from '../useSecondsLeft'

export function OperatorDeskPage() {
  const { user, isStaff } = useAuth()
  const navigate = useNavigate()

  const [counters, setCounters] = useState<DeskCounterView[]>([])
  const [selectedId, setSelectedId] = useState<string | null>(null)
  const [loading, setLoading] = useState(true)
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState<string | null>(null)
  const [missConfirming, setMissConfirming] = useState(false)
  const [missReason, setMissReason] = useState('')
  const callNextKeyRef = useRef<string | null>(null)

  useEffect(() => {
    if (!user) {
      navigate('/login', { state: { from: '/desk' }, replace: true })
    }
  }, [user, navigate])

  const load = useCallback(async () => {
    try {
      const data = await apiFetchWithRetry<DeskCounterView[]>('/api/v1/me/counters')
      setCounters(data)
      setSelectedId((prev) => prev && data.some((c) => c.id === prev) ? prev : data[0]?.id ?? null)
      return true
    } catch (err) {
      setError(err instanceof ApiClientError ? err.message : 'Unable to load operator desk.')
      return false
    } finally {
      setLoading(false)
    }
  }, [])

  useEffect(() => {
    if (user && isStaff) void load()
    else setLoading(false)
  }, [user, isStaff, load])

  const activeCounter = counters.find((c) => c.id === selectedId) ?? null
  const activeTicket = activeCounter?.activeTicket ?? null
  const heldByMe = Boolean(activeCounter?.open && activeCounter.currentOperatorId === user?.id)

  // Joins, cancellations and other counters appear here without pressing Refresh.
  const { connected, lastUpdated } = useLiveQueue({
    queueId: activeCounter?.todayQueueId ?? null,
    currentRevision: activeCounter?.todayQueueRevision ?? 0,
    onRefreshNeeded: load,
  })
  const secondsLeft = useSecondsLeft(
    activeTicket?.status === 'CALLED' ? activeTicket.missDeadlineAt : null,
    activeTicket?.serverTime ?? null
  )

  if (!user) return null
  if (!isStaff) {
    return (
      <div role="alert" className="bg-red-50 border border-red-300 rounded-xl p-6 text-red-900">
        Staff access is required to operate a counter.
      </div>
    )
  }

  const runAction = async (fn: () => Promise<void>) => {
    setBusy(true)
    setError(null)
    try {
      await fn()
      await load()
    } catch (err) {
      setError(err instanceof ApiClientError ? err.message : 'Action failed. Please try again.')
    } finally {
      setBusy(false)
    }
  }

  const toggleOpen = (open: boolean) =>
    activeCounter &&
    runAction(async () => {
      await apiFetch(`/api/v1/counters/${activeCounter.id}`, {
        method: 'PATCH',
        body: JSON.stringify({ open }),
      })
    })

  const callNext = () =>
    activeCounter &&
    runAction(async () => {
      if (!callNextKeyRef.current) callNextKeyRef.current = newIdempotencyKey()
      try {
        await apiFetch(`/api/v1/counters/${activeCounter.id}/call-next`, {
          method: 'POST',
          idempotencyKey: callNextKeyRef.current,
          allow204: true,
        })
        callNextKeyRef.current = null
      } catch (err) {
        if (err instanceof ApiClientError && err.status >= 400 && err.status < 500) {
          callNextKeyRef.current = null
        }
        throw err
      }
    })

  const startTicket = () =>
    activeTicket &&
    runAction(async () => {
      await apiFetch(`/api/v1/tickets/${activeTicket.id}/start`, { method: 'POST' })
    })

  const completeTicket = () =>
    activeTicket &&
    runAction(async () => {
      await apiFetch(`/api/v1/tickets/${activeTicket.id}/complete`, { method: 'POST' })
    })

  const missTicket = () =>
    activeTicket &&
    runAction(async () => {
      await apiFetch(`/api/v1/tickets/${activeTicket.id}/miss`, {
        method: 'POST',
        body: JSON.stringify({ reason: missReason.trim() }),
      })
      setMissConfirming(false)
      setMissReason('')
    })

  const recallTicket = (ticketId: string) =>
    runAction(async () => {
      await apiFetch(`/api/v1/tickets/${ticketId}/recall`, { method: 'POST' })
    })

  if (loading) return <p role="status" className="text-slate-600">Loading desk…</p>

  return (
    <section className="space-y-6">
      <div className="flex flex-wrap items-center justify-between gap-3">
        <div>
          <h1 className="text-2xl font-bold text-slate-900">Operator Desk</h1>
          <p className="text-sm text-slate-600">Pick a counter, serve the next visitor, or recall a missed ticket.</p>
          <p className="text-xs text-slate-600 mt-1">
            {connected ? 'Live updates connected' : `Not live. Last updated ${lastUpdated}`}
          </p>
        </div>
        <button
          type="button"
          onClick={() => {
            setError(null)
            void load()
          }}
          className="border border-slate-300 bg-white hover:bg-slate-50 px-3 py-1.5 rounded-lg text-sm cursor-pointer"
        >
          Refresh
        </button>
      </div>

      {error && (
        <div role="alert" className="bg-red-50 border border-red-300 text-red-900 rounded-lg px-4 py-3 text-sm">
          {error}
        </div>
      )}

      {counters.length === 0 ? (
        <div className="bg-white border border-slate-200 rounded-xl p-6 text-slate-600">
          No counters are assigned to your department yet.
        </div>
      ) : (
        <div className="grid gap-6 lg:grid-cols-3">
          <div className="space-y-2">
            <h2 className="text-sm font-bold uppercase tracking-wide text-slate-600">Counters</h2>
            {counters.map((c) => (
              <button
                key={c.id}
                type="button"
                onClick={() => { setSelectedId(c.id); setMissConfirming(false) }}
                className={`w-full text-left border rounded-xl p-4 cursor-pointer ${
                  c.id === selectedId
                    ? 'border-blue-600 bg-blue-50'
                    : 'border-slate-200 bg-white hover:bg-slate-50'
                }`}
              >
                <div className="flex items-center justify-between">
                  <span className="font-bold text-slate-900">{c.name}</span>
                  <span className="text-xs font-semibold text-slate-700">
                    {c.open ? '● Open' : '○ Closed'}
                  </span>
                </div>
                <p className="text-xs text-slate-600 mt-1">{c.serviceName}</p>
                {c.currentOperatorName && (
                  <p className="text-xs text-slate-700 mt-1">Held by: {c.currentOperatorName}</p>
                )}
              </button>
            ))}
          </div>

          {activeCounter && (
            <div className="lg:col-span-2 space-y-5">
              <div className="bg-white border border-slate-200 rounded-xl p-6 shadow-xs space-y-4">
                <div className="flex flex-wrap items-center justify-between gap-3">
                  <div>
                    <h2 className="text-xl font-bold text-slate-900">{activeCounter.name}</h2>
                    <p className="text-sm text-slate-600">
                      {activeCounter.serviceName} · Waiting: <strong>{activeCounter.waitingCount}</strong>
                      {activeCounter.todayQueueStatus && (
                        <> · Queue: <StatusBadge status={activeCounter.todayQueueStatus} /></>
                      )}
                    </p>
                  </div>
                  <div className="flex gap-2">
                    {!activeCounter.open && (
                      <button
                        type="button"
                        disabled={busy}
                        onClick={() => void toggleOpen(true)}
                        className="bg-emerald-700 hover:bg-emerald-800 disabled:opacity-50 text-white px-4 py-2 rounded-lg text-sm font-semibold cursor-pointer"
                      >
                        Open counter
                      </button>
                    )}
                    {activeCounter.open && heldByMe && !activeTicket && (
                      <button
                        type="button"
                        disabled={busy}
                        onClick={() => void toggleOpen(false)}
                        className="border border-slate-300 bg-white hover:bg-slate-50 disabled:opacity-50 px-4 py-2 rounded-lg text-sm font-medium cursor-pointer"
                      >
                        Close counter
                      </button>
                    )}
                  </div>
                </div>

                {activeTicket ? (
                  <div className="border-t border-slate-200 pt-4 space-y-4">
                    <div className="flex items-center justify-between">
                      <div>
                        <p className="text-xs text-slate-600 uppercase font-semibold">Active Ticket</p>
                        <p className="text-4xl font-extrabold font-mono text-slate-900">{activeTicket.code}</p>
                      </div>
                      <StatusBadge status={activeTicket.status} />
                    </div>

                    {heldByMe && activeTicket.status === 'CALLED' && (
                      <div className="space-y-3">
                        <div className="flex flex-wrap gap-2">
                          <button
                            type="button"
                            disabled={busy}
                            onClick={() => void startTicket()}
                            className="bg-blue-700 hover:bg-blue-800 disabled:opacity-50 text-white px-5 py-2.5 rounded-lg text-sm font-semibold cursor-pointer"
                          >
                            Start service
                          </button>
                          <button
                            type="button"
                            disabled={busy || secondsLeft === null || secondsLeft > 0}
                            onClick={() => setMissConfirming(true)}
                            className="border border-red-400 text-red-800 hover:bg-red-50 disabled:opacity-60 px-5 py-2.5 rounded-lg text-sm font-semibold cursor-pointer"
                          >
                            {secondsLeft ? `Mark missed (in ${minutesAndSeconds(secondsLeft)})` : 'Mark missed'}
                          </button>
                        </div>

                        {missConfirming && (
                          <div className="bg-red-50 border border-red-300 rounded-lg p-4 space-y-3">
                            <p className="text-sm font-medium text-red-950">
                              Confirm marking <strong>{activeTicket.code}</strong> as missed?
                            </p>
                            <label htmlFor="miss-reason" className="block text-xs font-medium text-red-950">
                              Reason (required)
                            </label>
                            <input
                              id="miss-reason"
                              type="text"
                              required
                              maxLength={280}
                              value={missReason}
                              onChange={(e) => setMissReason(e.target.value)}
                              placeholder="e.g. No response after 3 minutes"
                              className="w-full border border-red-300 rounded-lg px-3 py-2 text-sm bg-white"
                            />
                            <div className="flex gap-2">
                              <button
                                type="button"
                                disabled={busy || !missReason.trim()}
                                onClick={() => void missTicket()}
                                className="bg-red-700 hover:bg-red-800 disabled:opacity-50 text-white px-4 py-1.5 rounded-lg text-sm font-semibold cursor-pointer"
                              >
                                Confirm miss
                              </button>
                              <button
                                type="button"
                                onClick={() => setMissConfirming(false)}
                                className="border border-slate-300 bg-white px-4 py-1.5 rounded-lg text-sm cursor-pointer"
                              >
                                Cancel
                              </button>
                            </div>
                          </div>
                        )}
                      </div>
                    )}

                    {heldByMe && activeTicket.status === 'IN_SERVICE' && (
                      <button
                        type="button"
                        disabled={busy}
                        onClick={() => void completeTicket()}
                        className="bg-emerald-700 hover:bg-emerald-800 disabled:opacity-50 text-white px-5 py-2.5 rounded-lg text-sm font-semibold cursor-pointer"
                      >
                        Complete visit
                      </button>
                    )}
                  </div>
                ) : (
                  <div className="border-t border-slate-200 pt-4">
                    {heldByMe && (activeCounter.todayQueueStatus === 'OPEN' || activeCounter.todayQueueStatus === 'CLOSED') ? (
                      <button
                        type="button"
                        disabled={busy}
                        onClick={() => void callNext()}
                        className="bg-blue-700 hover:bg-blue-800 disabled:opacity-50 text-white px-6 py-3 rounded-lg font-semibold cursor-pointer"
                      >
                        {busy ? 'Calling…' : 'Call next'}
                      </button>
                    ) : (
                      <p className="text-sm text-slate-600">
                        {!activeCounter.open
                          ? 'Open this counter to call visitors.'
                          : !heldByMe
                            ? 'Another operator currently holds this counter.'
                            : 'Queue is not accepting call-next right now.'}
                      </p>
                    )}
                  </div>
                )}
              </div>

              <div className="bg-white border border-slate-200 rounded-xl p-6 shadow-xs">
                <h3 className="text-base font-bold text-slate-900 mb-3">Missed Tickets (Recall)</h3>
                {activeCounter.missedTickets.length === 0 ? (
                  <p className="text-sm text-slate-600">No missed tickets right now.</p>
                ) : (
                  <div className="space-y-2">
                    {activeCounter.missedTickets.map((mt) => (
                      <div key={mt.id} className="flex items-center justify-between border border-slate-200 rounded-lg px-4 py-2.5">
                        <div>
                          <span className="font-mono font-bold text-slate-900">{mt.code}</span>
                          <span className="text-xs text-slate-600 ml-2">Recalls used: {mt.recallCount}/1</span>
                        </div>
                        {mt.recallCount === 0 && activeCounter.todayQueueStatus === 'OPEN' && (
                          <button
                            type="button"
                            disabled={busy}
                            onClick={() => void recallTicket(mt.id)}
                            className="border border-blue-600 text-blue-800 hover:bg-blue-50 px-3 py-1 rounded-lg text-xs font-semibold cursor-pointer"
                          >
                            Recall to tail
                          </button>
                        )}
                      </div>
                    ))}
                  </div>
                )}
              </div>
            </div>
          )}
        </div>
      )}
    </section>
  )
}
