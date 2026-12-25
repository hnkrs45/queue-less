import React, { useCallback, useEffect, useState } from 'react'
import { Link, useNavigate } from 'react-router-dom'
import { ApiClientError, apiFetch, apiFetchWithRetry } from '../api'
import { useAuth } from '../auth'
import { StatusBadge } from '../components/StatusBadge'
import type {
  Department,
  QueueEventView,
  ReportResponse,
  ServicePublicResponse,
  ServiceSummary,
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
  const [report, setReport] = useState<ReportResponse | null>(null)

  const [error, setError] = useState<string | null>(null)
  const [message, setMessage] = useState<string | null>(null)
  const [busy, setBusy] = useState(false)

  // Forms
  const [pauseReason, setPauseReason] = useState('')
  const [finalizeConfirming, setFinalizeConfirming] = useState(false)
  const [newDeptName, setNewDeptName] = useState('')
  const [assignUserId, setAssignUserId] = useState('')
  const [assignDeptId, setAssignDeptId] = useState('')
  const [assignRole, setAssignRole] = useState<'OPERATOR' | 'ADMIN'>('OPERATOR')
  const [reportFrom, setReportFrom] = useState(() => new Date().toISOString().slice(0, 10))
  const [reportTo, setReportTo] = useState(() => new Date().toISOString().slice(0, 10))

  useEffect(() => {
    if (!user) {
      navigate('/login', { state: { from: '/admin' }, replace: true })
    }
  }, [user, navigate])

  const loadBase = useCallback(async () => {
    try {
      const [depts, svcs, usrs] = await Promise.all([
        apiFetchWithRetry<Department[]>('/api/v1/departments'),
        apiFetchWithRetry<ServiceSummary[]>('/api/v1/services'),
        apiFetchWithRetry<UserView[]>('/api/v1/users'),
      ])
      setDepartments(depts)
      setServices(svcs)
      setUsers(usrs)
      setSelectedServiceId((prev) => prev || svcs[0]?.id || '')
      setAssignDeptId((prev) => prev || depts[0]?.id || '')
      setAssignUserId((prev) => prev || usrs[0]?.id || '')
    } catch (err) {
      setError(err instanceof ApiClientError ? err.message : 'Unable to load admin data.')
    }
  }, [])

  const loadServiceDetail = useCallback(async (svcId: string) => {
    if (!svcId) return
    try {
      const detail = await apiFetchWithRetry<ServicePublicResponse>(`/api/v1/services/${svcId}`)
      setServiceDetail(detail)
      if (detail.todayQueue) {
        const ev = await apiFetchWithRetry<QueueEventView[]>(`/api/v1/queues/${detail.todayQueue.id}/events`)
        setEvents(ev)
      } else {
        setEvents([])
      }
    } catch (err) {
      setError(err instanceof ApiClientError ? err.message : 'Unable to load service details.')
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

  if (!user) return null
  if (!isAdmin) {
    return (
      <div role="alert" className="bg-red-50 border border-red-300 rounded-xl p-6 text-red-900">
        Administrator role is required to access this page.
      </div>
    )
  }

  const run = async (fn: () => Promise<void>, okMsg?: string) => {
    setBusy(true)
    setError(null)
    setMessage(null)
    try {
      await fn()
      if (okMsg) setMessage(okMsg)
      await loadBase()
      if (selectedServiceId) await loadServiceDetail(selectedServiceId)
    } catch (err) {
      setError(err instanceof ApiClientError ? err.message : 'Action failed.')
    } finally {
      setBusy(false)
    }
  }

  const q = serviceDetail?.todayQueue ?? null

  const createDept = (e: React.FormEvent) => {
    e.preventDefault()
    void run(async () => {
      await apiFetch('/api/v1/departments', {
        method: 'POST',
        body: JSON.stringify({ name: newDeptName.trim() }),
      })
      setNewDeptName('')
    }, 'Department created.')
  }

  const assignStaff = (e: React.FormEvent) => {
    e.preventDefault()
    void run(async () => {
      await apiFetch('/api/v1/staff-assignments', {
        method: 'POST',
        body: JSON.stringify({
          userId: assignUserId,
          departmentId: assignRole === 'OPERATOR' ? assignDeptId : null,
          role: assignRole,
        }),
      })
    }, 'Staff assignment saved.')
  }

  const loadReport = async () => {
    if (!selectedServiceId) return
    setError(null)
    try {
      const data = await apiFetch<ReportResponse>(
        `/api/v1/reports?serviceId=${selectedServiceId}&from=${reportFrom}&to=${reportTo}`
      )
      setReport(data)
    } catch (err) {
      setError(err instanceof ApiClientError ? err.message : 'Could not load report.')
    }
  }

  return (
    <section className="space-y-6">
      <div>
        <h1 className="text-2xl font-bold text-slate-900">Admin Console</h1>
        <p className="text-sm text-slate-600">Manage queues, activity logs, QR posters, staff assignments, and reports.</p>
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
                  <th className="py-2 pr-3">Time (UTC)</th>
                  <th className="py-2">Reason</th>
                </tr>
              </thead>
              <tbody>
                {events.map((ev) => (
                  <tr key={ev.id} className="border-b border-slate-100">
                    <td className="py-2 pr-3 font-mono text-xs">{ev.action}</td>
                    <td className="py-2 pr-3">{ev.actorDisplayName}</td>
                    <td className="py-2 pr-3 font-mono text-xs">{ev.occurredAt}</td>
                    <td className="py-2 text-slate-700">{ev.reason ?? '—'}</td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        )}
      </div>

      {/* Reports */}
      <div className="bg-white border border-slate-200 rounded-xl p-6 shadow-xs space-y-4">
        <h2 className="text-lg font-bold text-slate-900">Reports</h2>
        <div className="flex flex-wrap gap-3 items-end">
          <div>
            <label htmlFor="rep-from" className="block text-xs text-slate-600 mb-1">From</label>
            <input id="rep-from" type="date" value={reportFrom} onChange={(e) => setReportFrom(e.target.value)} className="border border-slate-300 rounded-lg px-3 py-1.5 text-sm" />
          </div>
          <div>
            <label htmlFor="rep-to" className="block text-xs text-slate-600 mb-1">To</label>
            <input id="rep-to" type="date" value={reportTo} onChange={(e) => setReportTo(e.target.value)} className="border border-slate-300 rounded-lg px-3 py-1.5 text-sm" />
          </div>
          <button
            type="button"
            onClick={() => void loadReport()}
            className="bg-blue-700 hover:bg-blue-800 text-white px-4 py-1.5 rounded-lg text-sm font-semibold cursor-pointer"
          >
            Run report
          </button>
        </div>

        {report && (
          <dl className="grid grid-cols-2 sm:grid-cols-4 gap-4 pt-3 border-t border-slate-100 text-sm">
            <div><dt className="text-slate-600">Issued</dt><dd className="text-xl font-bold">{report.issuedTickets}</dd></div>
            <div><dt className="text-slate-600">Completed</dt><dd className="text-xl font-bold">{report.completedTickets}</dd></div>
            <div><dt className="text-slate-600">Mean wait (min)</dt><dd className="text-xl font-bold">{report.meanWaitMinutes ?? '—'}</dd></div>
            <div><dt className="text-slate-600">Mean service (min)</dt><dd className="text-xl font-bold">{report.meanServiceMinutes ?? '—'}</dd></div>
            <div><dt className="text-slate-600">Abandonment rate</dt><dd className="text-xl font-bold">{report.dayEndAbandonmentRate ?? '—'}</dd></div>
            <div><dt className="text-slate-600">Final misses</dt><dd className="text-xl font-bold">{report.finalMissedTickets}</dd></div>
            <div><dt className="text-slate-600">Cancelled</dt><dd className="text-xl font-bold">{report.cancelledTickets}</dd></div>
          </dl>
        )}
      </div>

      {/* Departments & Staff Assignment */}
      <div className="grid gap-6 md:grid-cols-2">
        <form onSubmit={createDept} className="bg-white border border-slate-200 rounded-xl p-6 shadow-xs space-y-3">
          <h2 className="text-base font-bold text-slate-900">Create Department</h2>
          <input
            type="text"
            required
            placeholder="Department name"
            value={newDeptName}
            onChange={(e) => setNewDeptName(e.target.value)}
            className="w-full border border-slate-300 rounded-lg px-3 py-2 text-sm"
          />
          <button type="submit" disabled={busy} className="bg-blue-700 text-white px-4 py-2 rounded-lg text-sm font-semibold cursor-pointer">
            Add department
          </button>
        </form>

        <form onSubmit={assignStaff} className="bg-white border border-slate-200 rounded-xl p-6 shadow-xs space-y-3">
          <h2 className="text-base font-bold text-slate-900">Assign Staff</h2>
          <select value={assignUserId} onChange={(e) => setAssignUserId(e.target.value)} className="w-full border border-slate-300 rounded-lg px-3 py-2 text-sm bg-white">
            {users.map((u) => (
              <option key={u.id} value={u.id}>{u.displayName} ({u.email})</option>
            ))}
          </select>
          <select value={assignRole} onChange={(e) => setAssignRole(e.target.value as 'OPERATOR' | 'ADMIN')} className="w-full border border-slate-300 rounded-lg px-3 py-2 text-sm bg-white">
            <option value="OPERATOR">OPERATOR</option>
            <option value="ADMIN">ADMIN</option>
          </select>
          {assignRole === 'OPERATOR' && (
            <select value={assignDeptId} onChange={(e) => setAssignDeptId(e.target.value)} className="w-full border border-slate-300 rounded-lg px-3 py-2 text-sm bg-white">
              {departments.map((d) => (
                <option key={d.id} value={d.id}>{d.name}</option>
              ))}
            </select>
          )}
          <button type="submit" disabled={busy} className="bg-blue-700 text-white px-4 py-2 rounded-lg text-sm font-semibold cursor-pointer">
            Save assignment
          </button>
        </form>
      </div>
    </section>
  )
}
