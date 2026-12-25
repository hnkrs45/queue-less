import { useEffect, useState } from 'react'
import { Link } from 'react-router-dom'
import { apiFetchWithRetry } from '../api'
import type { ServiceSummary } from '../types'

export function ServicesListPage() {
  const [services, setServices] = useState<ServiceSummary[]>([])
  const [loading, setLoading] = useState(true)
  const [error, setError] = useState<string | null>(null)

  const load = async () => {
    setLoading(true)
    setError(null)
    try {
      const data = await apiFetchWithRetry<ServiceSummary[]>('/api/v1/services')
      setServices(data)
    } catch {
      setError('Unable to load services right now. Please try again.')
    } finally {
      setLoading(false)
    }
  }

  useEffect(() => {
    void load()
  }, [])

  if (loading) {
    return <p role="status" className="text-slate-600">Loading services…</p>
  }

  if (error) {
    return (
      <div role="alert" className="bg-red-50 border border-red-300 rounded-lg p-4 text-red-900">
        <p className="mb-3">{error}</p>
        <button
          type="button"
          onClick={() => void load()}
          className="bg-red-700 text-white px-4 py-1.5 rounded text-sm cursor-pointer"
        >
          Retry
        </button>
      </div>
    )
  }

  return (
    <section>
      <h1 className="text-2xl font-bold text-slate-900 mb-2">Campus Services</h1>
      <p className="text-sm text-slate-600 mb-6">
        Select a service desk to check live wait status and join the virtual queue.
      </p>

      {services.length === 0 ? (
        <div className="bg-white border border-slate-200 rounded-xl p-6 text-slate-600">
          No services are configured yet.
        </div>
      ) : (
        <div className="grid gap-4 sm:grid-cols-2">
          {services.map((s) => (
            <article key={s.id} className="bg-white border border-slate-200 rounded-xl p-5 shadow-xs flex flex-col gap-3">
              <div>
                <p className="text-xs font-semibold uppercase tracking-wide text-blue-800">{s.departmentName}</p>
                <h2 className="text-lg font-bold text-slate-900 mt-0.5">{s.name}</h2>
                <p className="text-sm text-slate-600 mt-1">
                  Prefix: <span className="font-mono font-semibold">{s.prefix}</span> · Hours:{' '}
                  {s.openingTime.slice(0, 5)}–{s.closingTime.slice(0, 5)} IST
                </p>
              </div>
              <div className="flex flex-wrap gap-2 mt-auto">
                <Link
                  to={`/services/${s.id}`}
                  className="bg-blue-700 hover:bg-blue-800 text-white text-sm font-medium px-4 py-2 rounded-lg"
                >
                  Open service
                </Link>
              </div>
            </article>
          ))}
        </div>
      )}
    </section>
  )
}
