import { useEffect, useState } from 'react'
import { Link, useNavigate } from 'react-router-dom'
import { ApiClientError, apiFetchWithRetry } from '../api'
import { useAuth } from '../auth'
import { StatusBadge } from '../components/StatusBadge'
import type { TicketResponse } from '../types'

export function MyTicketsPage() {
  const { user } = useAuth()
  const navigate = useNavigate()
  const [tickets, setTickets] = useState<TicketResponse[]>([])
  const [loading, setLoading] = useState(true)
  const [error, setError] = useState<string | null>(null)

  useEffect(() => {
    if (!user) {
      navigate('/login', { state: { from: '/me/tickets' }, replace: true })
      return
    }
    const load = async () => {
      try {
        const data = await apiFetchWithRetry<TicketResponse[]>('/api/v1/me/tickets')
        setTickets(data)
      } catch (err) {
        setError(err instanceof ApiClientError ? err.message : 'Unable to load your tickets.')
      } finally {
        setLoading(false)
      }
    }
    void load()
  }, [user, navigate])

  if (!user) return null
  if (loading) return <p role="status" className="text-slate-600">Loading your tickets…</p>
  if (error) return <p role="alert" className="text-red-800">{error}</p>

  return (
    <section className="space-y-4">
      <h1 className="text-2xl font-bold text-slate-900">My Tickets</h1>
      {tickets.length === 0 ? (
        <div className="bg-white border border-slate-200 rounded-xl p-6 text-slate-600">
          You have not joined any queues yet. <Link to="/" className="text-blue-800 underline">Browse services</Link>.
        </div>
      ) : (
        <div className="space-y-3">
          {tickets.map((t) => (
            <Link
              key={t.id}
              to={`/tickets/${t.id}`}
              className="block bg-white border border-slate-200 hover:border-blue-400 rounded-xl p-4 shadow-xs"
            >
              <div className="flex items-center justify-between gap-3">
                <div>
                  <p className="text-lg font-bold font-mono text-slate-900">{t.code}</p>
                  <p className="text-sm text-slate-600">{t.serviceName} · {t.localDate}</p>
                </div>
                <div className="flex flex-col items-end gap-1">
                  <StatusBadge status={t.status} />
                  {t.feedbackRating != null && (
                    <span className="text-xs text-slate-600">Rated {t.feedbackRating}/5</span>
                  )}
                </div>
              </div>
            </Link>
          ))}
        </div>
      )}
    </section>
  )
}
