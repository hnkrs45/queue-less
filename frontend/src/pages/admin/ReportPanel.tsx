import React, { useState } from 'react'
import { ApiClientError, apiFetchWithRetry } from '../../api'
import { campusToday } from '../../time'
import type { DeskCounterView, ReportResponse } from '../../types'
import { card, input, label, primary } from './ui'

/** Remount with key={serviceId}, so a report never outlives the service it describes. */
export function ReportPanel({ serviceId, counters }: { serviceId: string; counters: DeskCounterView[] }) {
  const [from, setFrom] = useState(campusToday)
  const [to, setTo] = useState(campusToday)
  const [counterId, setCounterId] = useState('')
  const [report, setReport] = useState<ReportResponse | null>(null)
  const [error, setError] = useState<string | null>(null)
  const [loading, setLoading] = useState(false)

  const load = async (e: React.FormEvent) => {
    e.preventDefault()
    setLoading(true)
    setError(null)
    try {
      const query = new URLSearchParams({ serviceId, from, to, ...(counterId ? { counterId } : {}) })
      setReport(await apiFetchWithRetry<ReportResponse>(`/api/v1/reports?${query}`))
    } catch (err) {
      setReport(null)
      setError(err instanceof ApiClientError ? err.message : 'Could not load the report.')
    } finally {
      setLoading(false)
    }
  }

  const figures: [string, string | number | null][] = report
    ? [
        ['Tickets issued', report.issuedTickets],
        ['Completed', report.completedTickets],
        ['Missed for good', report.finalMissedTickets],
        ['Cancelled', report.cancelledTickets],
        ['Average wait', report.meanWaitMinutes === null ? null : `${report.meanWaitMinutes} min`],
        ['Average visit', report.meanServiceMinutes === null ? null : `${report.meanServiceMinutes} min`],
        ['Left without service', report.dayEndAbandonmentRate === null ? null : `${(report.dayEndAbandonmentRate * 100).toFixed(1)}%`],
      ]
    : []

  return (
    <div className={card}>
      <h2 className="text-lg font-bold text-slate-900">Reports</h2>
      <form onSubmit={(e) => void load(e)} className="flex flex-wrap gap-3 items-end">
        <div>
          <label htmlFor="rep-from" className={label}>From</label>
          <input id="rep-from" type="date" required max={to} value={from} onChange={(e) => setFrom(e.target.value)} className={input} />
        </div>
        <div>
          <label htmlFor="rep-to" className={label}>To</label>
          <input id="rep-to" type="date" required min={from} value={to} onChange={(e) => setTo(e.target.value)} className={input} />
        </div>
        <div>
          <label htmlFor="rep-counter" className={label}>Counter</label>
          <select id="rep-counter" value={counterId} onChange={(e) => setCounterId(e.target.value)} className={input}>
            <option value="">All counters</option>
            {counters.map((c) => <option key={c.id} value={c.id}>{c.name}</option>)}
          </select>
        </div>
        <button type="submit" disabled={loading} className={primary}>{loading ? 'Loading…' : 'Run report'}</button>
      </form>

      {error && <p role="alert" className="text-sm text-red-800">{error}</p>}
      {report && (
        <div className="space-y-5 border-t border-slate-100 pt-4">
          <dl className="grid grid-cols-2 sm:grid-cols-4 gap-4 text-sm">
            {figures.map(([name, value]) => (
              <div key={name}>
                <dt className="text-slate-600">{name}</dt>
                <dd className="text-xl font-bold text-slate-900">{value ?? '—'}</dd>
              </div>
            ))}
          </dl>
          <div className="grid gap-6 sm:grid-cols-2">
            <Tally caption="Completed visits by counter" head="Counter" rows={Object.entries(report.completedByCounter)} />
            <Tally
              caption="Tickets taken by hour"
              head="Hour"
              rows={Object.entries(report.joinsByLocalHour).map(([h, n]) => [`${h.padStart(2, '0')}:00`, n])}
            />
          </div>
        </div>
      )}
    </div>
  )
}

function Tally({ caption, head, rows }: { caption: string; head: string; rows: [string, number][] }) {
  return (
    <table className="w-full text-sm text-left">
      <caption className="text-left font-semibold text-slate-900 pb-1">{caption}</caption>
      <thead>
        <tr className="border-b border-slate-200 text-slate-600">
          <th scope="col" className="py-1">{head}</th>
          <th scope="col" className="py-1 text-right">Count</th>
        </tr>
      </thead>
      <tbody>
        {rows.length === 0 && <tr><td colSpan={2} className="py-1 text-slate-600">None in this range</td></tr>}
        {rows.map(([name, count]) => (
          <tr key={name} className="border-b border-slate-100">
            <td className="py-1">{name}</td>
            <td className="py-1 text-right font-mono">{count}</td>
          </tr>
        ))}
      </tbody>
    </table>
  )
}
