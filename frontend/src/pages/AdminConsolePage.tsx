import { useCallback, useEffect, useState } from 'react'
import { Link, useNavigate } from 'react-router-dom'
import { ApiClientError, apiFetch, apiFetchWithRetry } from '../api'
import { useAuth } from '../auth'
import { StatusBadge } from '../components/StatusBadge'
import { formatCampusTime } from '../time'
import { useLiveQueue } from '../useLiveQueue'
import { ReportPanel } from './admin/ReportPanel'
import { ServiceSetup } from './admin/ServiceSetup'
import { StaffSetup } from './admin/StaffSetup'
import type { Run } from './admin/ui'
import type {
  Department,
  DeskCounterView,
  QueueEventView,
  ServicePublicResponse,
  ServiceSummary,
  StaffAssignment,
  UserView,
} from '../types'

export function AdminConsolePage() {
  const { user, isAdmin } = useAuth()
  const navigate = useNavigate()

  const [departments, setDepartments] = useState<Department[]>([])
  const [services, setServices] = useState<ServiceSummary[]>([])
  const [selectedServiceId, setSelectedServiceId] = useState<string>('')
  const [serviceDetail, setServiceDetail] = useState<ServicePublicResponse | null>(null)
  const [events, setEvents] = useState<QueueEventView[]>([])
  const [users, setUsers] = useState<UserView[]>([])
  const [assignments, setAssignments] = useState<StaffAssignment[]>([])
  const [counters, setCounters] = useState<DeskCounterView[]>([])

  const [error, setError] = useState<string | null>(null)
  const [message, setMessage] = useState<string | null>(null)
  const [busy, setBusy] = useState(false)

  // Forms
  const [pauseReason, setPauseReason] = useState('')
  const [finalizeConfirming, setFinalizeConfirming] = useState(false)

  useEffect(() => {
    if (!user) {
      navigate('/login', { state: { from: '/admin' }, replace: true })
    }
  }, [user, navigate])

  const loadBase = useCallback(async () => {
    try {
      const [depts, svcs, usrs, staff, desks] = await Promise.all([
        apiFetchWithRetry<Department[]>('/api/v1/departments'),
        apiFetchWithRetry<ServiceSummary[]>('/api/v1/services'),
        apiFetchWithRetry<UserView[]>('/api/v1/users'),
        apiFetchWithRetry<StaffAssignment[]>('/api/v1/staff-assignments'),
        apiFetchWithRetry<DeskCounterView[]>('/api/v1/me/counters'),
      ])
      setDepartments(depts)
      setServices(svcs)
      setUsers(usrs)
      setAssignments(staff)
      setCounters(desks)
      setSelectedServiceId((prev) => prev || svcs[0]?.id || '')
    } catch (err) {
      setError(err instanceof ApiClientError ? err.message : 'Unable to load admin data.')
    }
  }, [])

  const loadServiceDetail = useCallback(async (svcId: string) => {
    if (!svcId) return false
    try {
      const detail = await apiFetchWithRetry<ServicePublicResponse>(`/api/v1/services/${svcId}`)
      setServiceDetail(detail)
      if (detail.todayQueue) {
        const ev = await apiFetchWithRetry<QueueEventView[]>(`/api/v1/queues/${detail.todayQueue.id}/events`)
        setEvents(ev)
      } else {
        setEvents([])
      }
      return true
    } catch (err) {
      setError(err instanceof ApiClientError ? err.message : 'Unable to load service details.')
      return false
    }
  }, [])

  useEffect(() => {
    if (user && isAdmin) void loadBase()
  }, [user, isAdmin, loadBase])

  useEffect(() => {
    if (user && isAdmin && selectedServiceId) {
      void loadServiceDetail(selectedServiceId)
    }
  }, [user, isAdmin, selectedServiceId, loadServiceDetail])

  const { connected, lastUpdated } = useLiveQueue({
    queueId: serviceDetail?.todayQueue?.id ?? null,
    currentRevision: serviceDetail?.todayQueue?.revision ?? 0,
    onRefreshNeeded: async () => {
      void loadBase()
      return loadServiceDetail(selectedServiceId)
    },
  })

  if (!user) return null
  if (!isAdmin) {
    return (
      <div role="alert" className="bg-red-50 border border-red-300 rounded-xl p-6 text-red-900">
        Administrator role is required to access this page.
      </div>
    )
  }

  const run: Run = async (action, done) => {
    setBusy(true)
    setError(null)
    setMessage(null)
    try {
      await action()
      setMessage(done)
      await loadBase()
      if (selectedServiceId) await loadServiceDetail(selectedServiceId)
      return true
    } catch (err) {
      setError(err instanceof ApiClientError ? err.message : 'That did not work. Please try again.')
      return false
    } finally {
      setBusy(false)
    }
  }

  const q = serviceDetail?.todayQueue ?? null

  const earlierDay = q !== null && q.localDate !== serviceDetail?.currentLocalDate
  const service = services.find((s) => s.id === selectedServiceId) ?? null
  const serviceCounters = counters.filter((c) => c.serviceId === selectedServiceId)

  return (
    <section className="space-y-6">
      <div>
        <h1 className="text-2xl font-bold text-slate-900">Admin Console</h1>
        <p className="text-sm text-slate-600">Run the day, read reports, and set up services, counters and staff.</p>
      </div>

      {error && <div role="alert" className="bg-red-50 border border-red-300 text-red-900 rounded-lg px-4 py-3 text-sm">{error}</div>}
      {message && <div role="status" className="bg-emerald-50 border border-emerald-300 text-emerald-900 rounded-lg px-4 py-3 text-sm">{message}</div>}

      {/* Service selector + queue controls */}
      <div className="bg-white border border-slate-200 rounded-xl p-6 shadow-xs space-y-4">
        <div className="flex flex-wrap items-center justify-between gap-3">
          <div>
            <label htmlFor="admin-service" className="block text-xs font-semibold uppercase text-slate-600 mb-1">
              Selected Service
            </label>
            <select
              id="admin-service"
              value={selectedServiceId}
              onChange={(e) => setSelectedServiceId(e.target.value)}
              className="border border-slate-300 rounded-lg px-3 py-2 text-sm bg-white"
            >
              {services.map((s) => (
                <option key={s.id} value={s.id}>
                  {s.name} ({s.prefix}) — {s.departmentName}
                </option>
              ))}
            </select>
          </div>

          {selectedServiceId && (
            <div className="flex flex-wrap gap-2">
              <Link
                to={`/admin/services/${selectedServiceId}/qr`}
                className="border border-blue-600 text-blue-800 hover:bg-blue-50 px-3 py-2 rounded-lg text-sm font-medium"
              >
                Printable QR page
              </Link>
              {q && (
                <Link
                  to={`/queues/${q.id}/board`}
                  className="border border-slate-300 text-slate-800 hover:bg-slate-50 px-3 py-2 rounded-lg text-sm font-medium"
                >
                  Open live board
                </Link>
              )}
            </div>
          )}
        </div>

        <div className="border-t border-slate-200 pt-4 space-y-4">
          {earlierDay && (
            <p className="bg-amber-50 border border-amber-400 text-amber-950 rounded-lg px-4 py-3 text-sm">
              This queue is from {q.localDate}. Close and finalize it, then open today’s queue.
            </p>
          )}
          {!q ? (
            <button
              type="button"
              disabled={busy || !selectedServiceId}
              onClick={() =>
                void run(async () => {
                  await apiFetch(`/api/v1/services/${selectedServiceId}/queues`, { method: 'POST' })
                }, 'Today’s queue opened.')
              }
              className="bg-blue-700 hover:bg-blue-800 disabled:opacity-50 text-white px-5 py-2.5 rounded-lg text-sm font-semibold cursor-pointer"
            >
              Open today’s queue
            </button>
          ) : (
            <div className="space-y-4">
              <div className="flex flex-wrap items-center gap-4 text-sm">
                <StatusBadge status={q.status} />
                <span>Date: <strong>{q.localDate}</strong></span>
                <span>Issued: <strong>{q.issuedCount}/{q.dailyCapacity}</strong></span>
                <span>Waiting: <strong>{q.waitingCount}</strong></span>
                <span>Revision: <strong className="font-mono">{q.revision}</strong></span>
              </div>

              <p className="text-xs text-slate-600">
                {connected ? 'Live updates connected' : `Not live. Last updated ${lastUpdated}`}
              </p>

              {q.status !== 'FINALIZED' && (
                <div className="flex flex-wrap gap-2 items-center">
                  {q.status !== 'OPEN' && (
                    <button
                      type="button"
                      disabled={busy}
                      onClick={() =>
                        void run(async () => {
                          await apiFetch(`/api/v1/queues/${q.id}`, {
                            method: 'PATCH',
                            body: JSON.stringify({ status: 'OPEN' }),
                          })
                        }, 'Queue resumed.')
                      }
                      className="bg-emerald-700 hover:bg-emerald-800 text-white px-4 py-2 rounded-lg text-sm font-semibold cursor-pointer"
                    >
                      Resume / Open
                    </button>
                  )}

                  {q.status === 'OPEN' && (
                    <>
                      <input
                        type="text"
                        aria-label="Pause reason (required)"
                        maxLength={280}
                        placeholder="Pause reason (required)"
                        value={pauseReason}
                        onChange={(e) => setPauseReason(e.target.value)}
                        className="border border-slate-300 rounded-lg px-3 py-2 text-sm bg-white"
                      />
                      <button
                        type="button"
                        disabled={busy || !pauseReason.trim()}
                        onClick={() =>
                          void run(async () => {
                            await apiFetch(`/api/v1/queues/${q.id}`, {
                              method: 'PATCH',
                              body: JSON.stringify({ status: 'PAUSED', reason: pauseReason.trim() }),
                            })
                            setPauseReason('')
                          }, 'Queue paused.')
                        }
                        className="bg-amber-700 hover:bg-amber-800 disabled:opacity-50 text-white px-4 py-2 rounded-lg text-sm font-semibold cursor-pointer"
                      >
                        Pause
                      </button>
                    </>
                  )}

                  {q.status !== 'CLOSED' && (
                    <button
                      type="button"
                      disabled={busy}
                      onClick={() =>
                        void run(async () => {
                          await apiFetch(`/api/v1/queues/${q.id}`, {
                            method: 'PATCH',
                            body: JSON.stringify({ status: 'CLOSED' }),
                          })
                        }, 'Queue closed for draining.')
                      }
                      className="border border-slate-400 text-slate-900 hover:bg-slate-100 px-4 py-2 rounded-lg text-sm font-semibold cursor-pointer"
                    >
                      Close queue
                    </button>
                  )}

                  {q.status === 'CLOSED' && !finalizeConfirming && (
                    <button
                      type="button"
                      disabled={busy}
                      onClick={() => setFinalizeConfirming(true)}
                      className="bg-red-700 hover:bg-red-800 text-white px-4 py-2 rounded-lg text-sm font-semibold cursor-pointer"
                    >
                      Finalize day
                    </button>
                  )}
                </div>
              )}

              {finalizeConfirming && (
                <div className="bg-red-50 border border-red-300 rounded-lg p-4 space-y-3">
                  <p className="text-sm text-red-950 font-medium">
                    Confirm finalizing this queue? Any leftover WAITING tickets will be cancelled with reason <code>DAY_ENDED</code>.
                  </p>
                  <div className="flex gap-2">
                    <button
                      type="button"
                      disabled={busy}
                      onClick={() =>
                        void run(async () => {
                          await apiFetch(`/api/v1/queues/${q.id}/finalize`, { method: 'POST' })
                          setFinalizeConfirming(false)
                        }, 'Queue finalized.')
                      }
                      className="bg-red-700 hover:bg-red-800 text-white px-4 py-1.5 rounded-lg text-sm font-semibold cursor-pointer"
                    >
                      Confirm finalize
                    </button>
                    <button
                      type="button"
                      onClick={() => setFinalizeConfirming(false)}
                      className="border border-slate-300 bg-white px-4 py-1.5 rounded-lg text-sm cursor-pointer"
                    >
                      Cancel
                    </button>
                  </div>
                </div>
              )}
            </div>
          )}
        </div>
      </div>

      {/* Activity Log */}
      <div className="bg-white border border-slate-200 rounded-xl p-6 shadow-xs">
        <h2 className="text-lg font-bold text-slate-900 mb-3">Queue Activity Log</h2>
        {events.length === 0 ? (
          <p className="text-sm text-slate-600">No queue events recorded yet.</p>
        ) : (
          <div className="overflow-x-auto">
            <table className="w-full text-sm text-left">
              <thead>
                <tr className="border-b border-slate-200 text-slate-600">
                  <th className="py-2 pr-3">Action</th>
                  <th className="py-2 pr-3">Actor</th>
                  <th className="py-2 pr-3">Time (IST)</th>
                  <th className="py-2">Reason</th>
                </tr>
              </thead>
              <tbody>
                {events.map((ev) => (
                  <tr key={ev.id} className="border-b border-slate-100">
                    <td className="py-2 pr-3 font-mono text-xs">{ev.action}</td>
                    <td className="py-2 pr-3">{ev.actorDisplayName}</td>
                    <td className="py-2 pr-3 font-mono text-xs">{formatCampusTime(ev.occurredAt)}</td>
                    <td className="py-2 text-slate-700">{ev.reason ?? '—'}</td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        )}
      </div>

      {selectedServiceId && <ReportPanel key={selectedServiceId} serviceId={selectedServiceId} counters={serviceCounters} />}

      <ServiceSetup
        departments={departments}
        service={service}
        counters={serviceCounters}
        users={users}
        assignments={assignments}
        busy={busy}
        run={run}
      />

      <StaffSetup
        currentUserId={user.id}
        departments={departments}
        users={users}
        assignments={assignments}
        busy={busy}
        run={run}
      />
    </section>
  )
}
