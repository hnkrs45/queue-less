import React, { useState } from 'react'
import { useLocation, useNavigate } from 'react-router-dom'
import { ApiClientError } from '../api'
import { useAuth } from '../auth'

export function AuthPage() {
  const { login, register } = useAuth()
  const navigate = useNavigate()
  const location = useLocation()
  const from = (location.state as { from?: string } | null)?.from || '/'

  const [mode, setMode] = useState<'login' | 'register'>('login')
  const [email, setEmail] = useState('')
  const [password, setPassword] = useState('')
  const [displayName, setDisplayName] = useState('')
  const [error, setError] = useState<string | null>(null)
  const [submitting, setSubmitting] = useState(false)

  const handleSubmit = async (e: React.FormEvent) => {
    e.preventDefault()
    setError(null)
    setSubmitting(true)
    try {
      if (mode === 'login') {
        await login(email, password)
      } else {
        await register(email, password, displayName)
      }
      navigate(from, { replace: true })
    } catch (err) {
      if (err instanceof ApiClientError) {
        setError(err.message)
      } else {
        setError('Could not reach the server. Please try again.')
      }
    } finally {
      setSubmitting(false)
    }
  }

  return (
    <section className="max-w-md mx-auto bg-white border border-slate-200 rounded-xl p-6 shadow-xs">
      <h1 className="text-2xl font-bold text-slate-900 mb-1">
        {mode === 'login' ? 'Sign in' : 'Create visitor account'}
      </h1>
      <p className="text-sm text-slate-600 mb-5">
        {mode === 'login'
          ? 'Sign in to join a queue, track your ticket, or open the staff desk.'
          : 'Public registration always creates a visitor account.'}
      </p>

      <div className="flex border border-slate-300 rounded-lg overflow-hidden mb-5" role="tablist">
        <button
          type="button"
          role="tab"
          aria-selected={mode === 'login'}
          onClick={() => { setMode('login'); setError(null) }}
          className={`flex-1 py-2 text-sm font-medium cursor-pointer ${
            mode === 'login' ? 'bg-blue-700 text-white' : 'bg-white text-slate-700 hover:bg-slate-50'
          }`}
        >
          Sign in
        </button>
        <button
          type="button"
          role="tab"
          aria-selected={mode === 'register'}
          onClick={() => { setMode('register'); setError(null) }}
          className={`flex-1 py-2 text-sm font-medium cursor-pointer ${
            mode === 'register' ? 'bg-blue-700 text-white' : 'bg-white text-slate-700 hover:bg-slate-50'
          }`}
        >
          Register
        </button>
      </div>

      {error && (
        <div role="alert" className="mb-4 rounded-lg bg-red-50 border border-red-300 text-red-900 px-3 py-2 text-sm">
          {error}
        </div>
      )}

      <form onSubmit={handleSubmit} className="space-y-4">
        {mode === 'register' && (
          <div>
            <label htmlFor="displayName" className="block text-sm font-medium text-slate-800 mb-1">
              Display name
            </label>
            <input
              id="displayName"
              type="text"
              required
              maxLength={120}
              value={displayName}
              onChange={(e) => setDisplayName(e.target.value)}
              className="w-full rounded-lg border border-slate-300 px-3 py-2 text-sm bg-white"
            />
          </div>
        )}

        <div>
          <label htmlFor="email" className="block text-sm font-medium text-slate-800 mb-1">
            Email address
          </label>
          <input
            id="email"
            type="email"
            required
            autoComplete="email"
            value={email}
            onChange={(e) => setEmail(e.target.value)}
            className="w-full rounded-lg border border-slate-300 px-3 py-2 text-sm bg-white"
          />
        </div>

        <div>
          <label htmlFor="password" className="block text-sm font-medium text-slate-800 mb-1">
            Password
          </label>
          <input
            id="password"
            type="password"
            required
            minLength={mode === 'register' ? 8 : 1}
            maxLength={mode === 'register' ? 72 : undefined}
            autoComplete={mode === 'login' ? 'current-password' : 'new-password'}
            value={password}
            onChange={(e) => setPassword(e.target.value)}
            className="w-full rounded-lg border border-slate-300 px-3 py-2 text-sm bg-white"
          />
          {mode === 'register' && (
            <p className="text-xs text-slate-600 mt-1">At least 8 characters.</p>
          )}
        </div>

        <button
          type="submit"
          disabled={submitting}
          className="w-full bg-blue-700 hover:bg-blue-800 disabled:bg-blue-300 text-white font-semibold py-2.5 rounded-lg text-sm cursor-pointer"
        >
          {submitting
            ? 'Please wait…'
            : mode === 'login'
              ? 'Sign in'
              : 'Create account'}
        </button>
      </form>
    </section>
  )
}
