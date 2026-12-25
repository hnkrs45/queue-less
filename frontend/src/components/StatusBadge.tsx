import type { QueueStatus, TicketStatus } from '../types'

type AnyStatus = QueueStatus | TicketStatus

const CONFIG: Record<AnyStatus, { label: string; symbol: string; cls: string }> = {
  OPEN: { label: 'Open', symbol: '●', cls: 'bg-emerald-50 text-emerald-900 border-emerald-300' },
  PAUSED: { label: 'Paused', symbol: '⏸', cls: 'bg-amber-50 text-amber-950 border-amber-400' },
  CLOSED: { label: 'Closed', symbol: '■', cls: 'bg-slate-100 text-slate-900 border-slate-400' },
  FINALIZED: { label: 'Finalized', symbol: '✓', cls: 'bg-slate-200 text-slate-900 border-slate-500' },
  WAITING: { label: 'Waiting', symbol: '◷', cls: 'bg-blue-50 text-blue-900 border-blue-300' },
  CALLED: { label: 'Called', symbol: '!', cls: 'bg-emerald-100 text-emerald-950 border-emerald-500' },
  IN_SERVICE: { label: 'In Service', symbol: '▶', cls: 'bg-indigo-50 text-indigo-950 border-indigo-400' },
  COMPLETED: { label: 'Completed', symbol: '✓', cls: 'bg-slate-100 text-slate-900 border-slate-400' },
  MISSED: { label: 'Missed', symbol: '✕', cls: 'bg-red-50 text-red-900 border-red-400' },
  CANCELLED: { label: 'Cancelled', symbol: '—', cls: 'bg-slate-100 text-slate-800 border-slate-400' },
}

export function StatusBadge({ status }: { status: AnyStatus }) {
  const c = CONFIG[status] ?? { label: status, symbol: '•', cls: 'bg-slate-100 text-slate-900 border-slate-300' }
  return (
    <span className={`inline-flex items-center gap-1.5 px-2.5 py-0.5 rounded-full text-xs font-semibold border ${c.cls}`}>
      <span aria-hidden="true">{c.symbol}</span>
      <span>{c.label}</span>
    </span>
  )
}
