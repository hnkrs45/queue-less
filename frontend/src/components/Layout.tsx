import React from 'react'
import { Link, useLocation } from 'react-router-dom'
import { useAuth } from '../auth'

export function Layout({ children }: { children: React.ReactNode }) {
  const { user, isStaff, isAdmin, expiringSoon, serverStarting, logout } = useAuth()
  const location = useLocation()

  return (
    <div className="min-h-screen flex flex-col bg-slate-50 text-slate-900">
      <a
        href="#main-content"
        className="sr-only focus:not-sr-only focus:absolute focus:top-2 focus:left-2 focus:bg-white focus:px-3 focus:py-2 focus:ring-2 focus:ring-blue-700 z-50"
      >
        Skip to main content
      </a>

      <header className="no-print bg-white border-b border-slate-200">
        <div className="max-w-5xl mx-auto px-4 py-3 flex flex-wrap items-center justify-between gap-3">
          <Link to="/" className="text-lg font-bold tracking-tight text-blue-900">
            QueueLess
          </Link>

          <nav aria-label="Main navigation" className="flex flex-wrap items-center gap-3 text-sm font-medium">
            <Link to="/" className="text-slate-700 hover:text-blue-800 px-2 py-1 rounded">
              Services
            </Link>
            {user && (
              <Link to="/me/tickets" className="text-slate-700 hover:text-blue-800 px-2 py-1 rounded">
                My Tickets
              </Link>
            )}
            {isStaff && (
              <Link to="/desk" className="text-slate-700 hover:text-blue-800 px-2 py-1 rounded">
                Operator Desk
              </Link>
            )}
            {isAdmin && (
              <Link to="/admin" className="text-slate-700 hover:text-blue-800 px-2 py-1 rounded">
                Admin
              </Link>
            )}
            {user ? (
              <button
                type="button"
                onClick={logout}
                className="text-slate-700 hover:text-red-800 border border-slate-300 px-3 py-1 rounded cursor-pointer"
              >
                Sign out
              </button>
            ) : (
              <Link
                to="/login"
                state={{ from: location.pathname }}
                className="bg-blue-700 text-white hover:bg-blue-800 px-3 py-1.5 rounded"
              >
                Sign in
              </Link>
            )}
          </nav>
        </div>
      </header>

      {serverStarting && (
        <div role="status" className="no-print bg-amber-50 border-b border-amber-300 text-amber-950 px-4 py-2 text-sm text-center">
          Server is starting, about a minute…
        </div>
      )}

      {expiringSoon && (
        <div role="alert" className="no-print bg-amber-100 border-b border-amber-400 text-amber-950 px-4 py-2 text-sm text-center font-medium">
          Your session expires in less than 5 minutes.{' '}
          <Link to="/login" state={{ from: location.pathname }} className="underline">
            Sign in again
          </Link>{' '}
          to stay connected.
        </div>
      )}

      <main id="main-content" className="flex-1 max-w-5xl w-full mx-auto px-4 py-6">
        {children}
      </main>

      <footer className="no-print border-t border-slate-200 bg-white text-slate-600 text-xs py-3 px-4 text-center">
        QueueLess — Campus Service Desk Virtual Queue (Pilot)
      </footer>
    </div>
  )
}
