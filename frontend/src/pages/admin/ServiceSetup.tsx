import React, { useEffect, useState } from 'react'
import { apiFetch } from '../../api'
import type { Department, DeskCounterView, ServiceSummary, StaffAssignment, UserView } from '../../types'
import { card, input, label, primary, secondary, type Run } from './ui'

interface Props {
  departments: Department[]
  service: ServiceSummary | null
  counters: DeskCounterView[]
  users: UserView[]
  assignments: StaffAssignment[]
  busy: boolean
  run: Run
}

const BLANK = {
  name: '', prefix: '', departmentId: '', openingTime: '09:00', closingTime: '17:00',
  dailyCapacity: 100, graceMinutes: 3, defaultServiceMinutes: 3,
}

export function ServiceSetup({ departments, service, counters, users, assignments, busy, run }: Props) {
  const [creating, setCreating] = useState(false)
  const [form, setForm] = useState(BLANK)
  const [counterName, setCounterName] = useState('')

  useEffect(() => {
    if (creating || !service) {
      setForm({ ...BLANK, departmentId: departments[0]?.id ?? '' })
    } else {
      setForm({
        name: service.name, prefix: service.prefix, departmentId: service.departmentId,
        openingTime: service.openingTime.slice(0, 5), closingTime: service.closingTime.slice(0, 5),
        dailyCapacity: service.dailyCapacity, graceMinutes: service.graceSeconds / 60,
        defaultServiceMinutes: service.defaultServiceMinutes,
      })
    }
  }, [creating, service, departments])

  const isNew = creating || !service
  const set = (key: keyof typeof BLANK) => (e: React.ChangeEvent<HTMLInputElement | HTMLSelectElement>) =>
    setForm((f) => ({ ...f, [key]: e.target.type === 'number' ? e.target.valueAsNumber : e.target.value }))

  const save = async (e: React.FormEvent) => {
    e.preventDefault()
    const config = {
      name: form.name.trim(), openingTime: form.openingTime, closingTime: form.closingTime,
      dailyCapacity: form.dailyCapacity, graceSeconds: Math.round(form.graceMinutes * 60),
      defaultServiceMinutes: form.defaultServiceMinutes,
    }
    const ok = await run(
      () =>
        isNew
          ? apiFetch('/api/v1/services', {
              method: 'POST',
              body: JSON.stringify({ ...config, departmentId: form.departmentId, prefix: form.prefix.trim() }),
            })
          : apiFetch(`/api/v1/services/${service.id}`, { method: 'PATCH', body: JSON.stringify(config) }),
      isNew ? 'Service created.' : 'Settings saved. They apply from the next opening.'
    )
    if (ok) setCreating(false)
  }

  const addCounter = async (e: React.FormEvent) => {
    e.preventDefault()
    const ok = await run(
      () => apiFetch('/api/v1/counters', {
        method: 'POST', body: JSON.stringify({ serviceId: service?.id, name: counterName.trim() }),
      }),
      'Counter added.'
    )
    if (ok) setCounterName('')
  }

  const staff = users.filter((u) =>
    assignments.some((a) => a.userId === u.id && (a.role === 'ADMIN' || a.departmentId === service?.departmentId))
  )

  return (
    <div className="grid gap-6 md:grid-cols-2">
      <form onSubmit={(e) => void save(e)} className={card} aria-labelledby="service-form-heading">
        <div className="flex items-center justify-between gap-3">
          <h2 id="service-form-heading" className="text-lg font-bold text-slate-900">
            {isNew ? 'New service' : 'Service settings'}
          </h2>
          {service && (
            <button type="button" className={secondary} onClick={() => setCreating((c) => !c)}>
              {creating ? 'Back to settings' : 'New service'}
            </button>
          )}
        </div>
        <div>
          <label htmlFor="svc-name" className={label}>Service name</label>
          <input id="svc-name" required maxLength={160} value={form.name} onChange={set('name')} className={input} />
        </div>
        {isNew && (
          <div className="grid grid-cols-2 gap-3">
            <div>
              <label htmlFor="svc-dept" className={label}>Department</label>
              <select id="svc-dept" required value={form.departmentId} onChange={set('departmentId')} className={input}>
                {departments.map((d) => <option key={d.id} value={d.id}>{d.name}</option>)}
              </select>
            </div>
            <div>
              <label htmlFor="svc-prefix" className={label}>Ticket prefix</label>
              <input id="svc-prefix" required pattern="[A-Za-z0-9]{1,10}" title="1 to 10 letters or digits" value={form.prefix} onChange={set('prefix')} className={input} />
            </div>
          </div>
        )}
        <div className="grid grid-cols-2 gap-3">
          <div>
            <label htmlFor="svc-opens" className={label}>Opens</label>
            <input id="svc-opens" type="time" required value={form.openingTime} onChange={set('openingTime')} className={input} />
          </div>
          <div>
            <label htmlFor="svc-closes" className={label}>Closes</label>
            <input id="svc-closes" type="time" required value={form.closingTime} onChange={set('closingTime')} className={input} />
          </div>
          <div>
            <label htmlFor="svc-capacity" className={label}>Tickets per day</label>
            <input id="svc-capacity" type="number" required min={1} max={10000} value={form.dailyCapacity} onChange={set('dailyCapacity')} className={input} />
          </div>
          <div>
            <label htmlFor="svc-grace" className={label}>Grace period (minutes)</label>
            <input id="svc-grace" type="number" required min={0.5} max={60} step="any" value={form.graceMinutes} onChange={set('graceMinutes')} className={input} />
          </div>
          <div>
            <label htmlFor="svc-minutes" className={label}>Usual visit (minutes)</label>
            <input id="svc-minutes" type="number" required min={1} max={120} value={form.defaultServiceMinutes} onChange={set('defaultServiceMinutes')} className={input} />
          </div>
        </div>
        <button type="submit" disabled={busy} className={primary}>{isNew ? 'Create service' : 'Save settings'}</button>
      </form>

      {service && (
        <div className={card}>
          <h2 className="text-lg font-bold text-slate-900">Counters for {service.name}</h2>
          {counters.length === 0 && <p className="text-sm text-slate-600">No counters yet.</p>}
          <ul className="space-y-3">
            {counters.map((c) => (
              <li key={c.id} className="border border-slate-200 rounded-lg p-3 space-y-2">
                <p className="text-sm">
                  <strong>{c.name}</strong> · {c.open ? 'Open' : 'Closed'}
                  {c.activeTicket && <> · serving <span className="font-mono">{c.activeTicket.code}</span></>}
                </p>
                {c.open && (
                  <div>
                    <label htmlFor={`op-${c.id}`} className={label}>Operator (moves the active ticket too)</label>
                    <select
                      id={`op-${c.id}`}
                      disabled={busy}
                      value={c.currentOperatorId ?? ''}
                      onChange={(e) =>
                        void run(
                          () => apiFetch(`/api/v1/counters/${c.id}`, {
                            method: 'PATCH', body: JSON.stringify({ assignOperatorId: e.target.value }),
                          }),
                          `${c.name} moved to another operator.`
                        )
                      }
                      className={input}
                    >
                      {!staff.some((u) => u.id === c.currentOperatorId) && (
                        <option value={c.currentOperatorId ?? ''}>{c.currentOperatorName ?? 'Nobody'}</option>
                      )}
                      {staff.map((u) => <option key={u.id} value={u.id}>{u.displayName}</option>)}
                    </select>
                  </div>
                )}
              </li>
            ))}
          </ul>
          <form onSubmit={(e) => void addCounter(e)} className="flex gap-2 items-end">
            <div className="flex-1">
              <label htmlFor="counter-name" className={label}>New counter name</label>
              <input id="counter-name" required maxLength={80} value={counterName} onChange={(e) => setCounterName(e.target.value)} className={input} />
            </div>
            <button type="submit" disabled={busy} className={primary}>Add counter</button>
          </form>
        </div>
      )}
    </div>
  )
}
