import React, { useState } from 'react'
import { apiFetch } from '../../api'
import type { Department, StaffAssignment, StaffRole, UserView } from '../../types'
import { card, input, label, primary, secondary, type Run } from './ui'

interface Props {
  currentUserId: string
  departments: Department[]
  users: UserView[]
  assignments: StaffAssignment[]
  busy: boolean
  run: Run
}

export function StaffSetup({ currentUserId, departments, users, assignments, busy, run }: Props) {
  const [deptName, setDeptName] = useState('')
  const [userId, setUserId] = useState('')
  const [role, setRole] = useState<StaffRole>('OPERATOR')
  const [deptId, setDeptId] = useState('')
  const [removing, setRemoving] = useState<string | null>(null)

  const nameOf = (id: string) => users.find((u) => u.id === id)?.displayName ?? 'Unknown'
  const chosenDept = deptId || departments[0]?.id || ''

  const createDept = async (e: React.FormEvent) => {
    e.preventDefault()
    const ok = await run(
      () => apiFetch('/api/v1/departments', { method: 'POST', body: JSON.stringify({ name: deptName.trim() }) }),
      'Department created.'
    )
    if (ok) setDeptName('')
  }

  const assign = (e: React.FormEvent) => {
    e.preventDefault()
    void run(
      () => apiFetch('/api/v1/staff-assignments', {
        method: 'POST',
        body: JSON.stringify({ userId, departmentId: role === 'OPERATOR' ? chosenDept : null, role }),
      }),
      'Staff member added.'
    )
  }

  return (
    <div className="grid gap-6 md:grid-cols-2">
      <div className={card}>
        <h2 className="text-lg font-bold text-slate-900">Staff</h2>
        <ul className="space-y-2">
          {assignments.map((a) => (
            <li key={a.id} className="flex flex-wrap items-center justify-between gap-2 text-sm border-b border-slate-100 pb-2">
              <span>
                <strong>{nameOf(a.userId)}</strong> ·{' '}
                {a.role === 'ADMIN' ? 'Administrator' : `Operator, ${departments.find((d) => d.id === a.departmentId)?.name ?? ''}`}
              </span>
              {!(a.role === 'ADMIN' && a.userId === currentUserId) &&
                (removing === a.id ? (
                  <span className="flex gap-2">
                    <button
                      type="button"
                      disabled={busy}
                      onClick={() => {
                        setRemoving(null)
                        void run(() => apiFetch(`/api/v1/staff-assignments/${a.id}`, { method: 'DELETE' }), 'Staff access removed.')
                      }}
                      className="bg-red-700 hover:bg-red-800 disabled:opacity-50 text-white px-3 py-1.5 rounded-lg text-sm font-semibold cursor-pointer"
                    >
                      Confirm removal
                    </button>
                    <button type="button" onClick={() => setRemoving(null)} className={secondary}>Keep</button>
                  </span>
                ) : (
                  <button type="button" onClick={() => setRemoving(a.id)} aria-label={`Remove ${nameOf(a.userId)}`} className={secondary}>
                    Remove
                  </button>
                ))}
            </li>
          ))}
        </ul>
      </div>

      <div className="space-y-6">
        <form onSubmit={assign} className={card}>
          <h2 className="text-lg font-bold text-slate-900">Add staff</h2>
          <p className="text-sm text-slate-600">The person registers as a visitor first, then appears here.</p>
          <div>
            <label htmlFor="staff-user" className={label}>Person</label>
            <select id="staff-user" required value={userId} onChange={(e) => setUserId(e.target.value)} className={input}>
              <option value="">Choose a person</option>
              {users.map((u) => <option key={u.id} value={u.id}>{u.displayName} ({u.email})</option>)}
            </select>
          </div>
          <div>
            <label htmlFor="staff-role" className={label}>Role</label>
            <select id="staff-role" value={role} onChange={(e) => setRole(e.target.value as StaffRole)} className={input}>
              <option value="OPERATOR">Operator</option>
              <option value="ADMIN">Administrator</option>
            </select>
          </div>
          {role === 'OPERATOR' && (
            <div>
              <label htmlFor="staff-dept" className={label}>Department</label>
              <select id="staff-dept" required value={chosenDept} onChange={(e) => setDeptId(e.target.value)} className={input}>
                {departments.map((d) => <option key={d.id} value={d.id}>{d.name}</option>)}
              </select>
            </div>
          )}
          <button type="submit" disabled={busy} className={primary}>Add staff member</button>
        </form>

        <form onSubmit={(e) => void createDept(e)} className={card}>
          <h2 className="text-lg font-bold text-slate-900">New department</h2>
          <div>
            <label htmlFor="dept-name" className={label}>Department name</label>
            <input id="dept-name" required maxLength={160} value={deptName} onChange={(e) => setDeptName(e.target.value)} className={input} />
          </div>
          <button type="submit" disabled={busy} className={primary}>Add department</button>
        </form>
      </div>
    </div>
  )
}
