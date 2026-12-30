import { useCallback, useEffect, useState } from 'react'
import { useParams } from 'react-router-dom'
import { apiFetchWithRetry } from '../api'
import { StatusBadge } from '../components/StatusBadge'
import type { PublicBoardResponse } from '../types'
import { useLiveQueue } from '../useLiveQueue'

export function PublicBoardPage() {
  const { id } = useParams<{ id: string }>()
  const [board, setBoard] = useState<PublicBoardResponse | null>(null)
  const [loading, setLoading] = useState(true)
  const [error, setError] = useState<string | null>(null)

  const load = useCallback(async () => {
    if (!id) return false
    try {
      const data = await apiFetchWithRetry<PublicBoardResponse>(`/api/v1/queues/${id}/board`)
      setBoard((prev) => (prev && data.queueId === prev.queueId && data.revision < prev.revision ? prev : data))
      setError(null)
      return true
    } catch {
      setError('Unable to load the public board.')
      return false
    } finally {
      setLoading(false)
    }
  }, [id])

  useEffect(() => {
    void load()
  }, [load])

  const { connected, lastUpdated } = useLiveQueue({
    queueId: id ?? null,
    currentRevision: board?.revision ?? 0,
    onRefreshNeeded: load,
  })

  if (loading) return <p role="status" className="text-slate-600">Loading board…</p>
  if (!board) return <p role="alert" className="text-red-800">{error || 'Board not found.'}</p>

  return (
    <section className="space-y-6">
      <div className="flex flex-wrap items-center justify-between gap-3">
        <div>
          <h1 className="text-2xl font-bold text-slate-900">{board.serviceName} — Live Board</h1>
          <p className="text-xs text-slate-600 mt-1">
            {connected ? 'Live updates connected' : `Disconnected — polling every 15s · Last updated ${lastUpdated}`}
          </p>
        </div>
        <StatusBadge status={board.status} />
      </div>

      {board.status === 'PAUSED' && board.pauseReason && (
        <div role="status" className="bg-amber-50 border border-amber-400 text-amber-950 rounded-xl p-4 text-sm font-medium">
          Queue paused: {board.pauseReason}
        </div>
      )}

      <div>
        <h2 className="text-lg font-bold text-slate-900 mb-3">Now Calling / Counters</h2>
        <div className="grid gap-4 sm:grid-cols-2">
          {board.counters.map((c) => (
            <div key={c.counterName} className="bg-white border border-slate-200 rounded-xl p-6 text-center shadow-xs">
              <p className="text-sm font-semibold text-slate-600">{c.counterName}</p>
              <p className="text-4xl font-extrabold font-mono text-blue-900 mt-2">
                {c.ticketCode ?? '—'}
              </p>
              <p className="text-xs text-slate-600 mt-1 uppercase">{c.ticketStatus.replace('_', ' ')}</p>
            </div>
          ))}
        </div>
      </div>

      <div className="bg-white border border-slate-200 rounded-xl p-6 shadow-xs">
        <h2 className="text-lg font-bold text-slate-900 mb-3">
          Waiting ({board.waitingCount})
        </h2>
        {board.waitingCodes.length === 0 ? (
          <p className="text-sm text-slate-600">No tickets currently waiting.</p>
        ) : (
          <div className="flex flex-wrap gap-2">
            {board.waitingCodes.map((code) => (
              <span
                key={code}
                className="px-3 py-1.5 rounded-lg bg-slate-100 border border-slate-300 font-mono font-semibold text-slate-900 text-sm"
              >
                {code}
              </span>
            ))}
          </div>
        )}
      </div>
    </section>
  )
}
