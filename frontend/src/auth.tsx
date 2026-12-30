import React, { createContext, useCallback, useContext, useEffect, useMemo, useState } from 'react'
import { apiFetch, setAuthToken, setColdStartHandler, setUnauthorizedHandler } from './api'
import type { AuthResponse, UserProfile } from './types'

interface AuthContextValue {
  user: UserProfile | null
  token: string | null
  expiresAt: number | null
  expiringSoon: boolean
  serverStarting: boolean
  isAdmin: boolean
  isStaff: boolean
  login: (email: string, password: string) => Promise<UserProfile>
  register: (email: string, password: string, displayName: string) => Promise<UserProfile>
  logout: () => void
}

const AuthContext = createContext<AuthContextValue | null>(null)

/** How long the token lasts by the server's own times, so a wrong device clock cannot end the session early. */
function lifetimeMs(token: string): number {
  const claims = JSON.parse(atob(token.split('.')[1].replace(/-/g, '+').replace(/_/g, '/'))) as { iat: number; exp: number }
  return (claims.exp - claims.iat) * 1000
}

export function AuthProvider({ children }: { children: React.ReactNode }) {
  // JWT lives strictly in memory — NEVER localStorage, sessionStorage, or URL.
  const [token, setToken] = useState<string | null>(null)
  const [user, setUser] = useState<UserProfile | null>(null)
  const [expiresAt, setExpiresAt] = useState<number | null>(null)
  const [expiringSoon, setExpiringSoon] = useState(false)
  const [serverStarting, setServerStarting] = useState(false)

  const logout = useCallback(() => {
    setToken(null)
    setUser(null)
    setExpiresAt(null)
    setExpiringSoon(false)
    setAuthToken(null)
  }, [])

  useEffect(() => {
    setUnauthorizedHandler(logout)
    setColdStartHandler(setServerStarting)
    return () => {
      setUnauthorizedHandler(null)
      setColdStartHandler(null)
    }
  }, [logout])

  useEffect(() => {
    if (!expiresAt) {
      setExpiringSoon(false)
      return
    }
    const tick = () => {
      const remainingMs = expiresAt - Date.now()
      if (remainingMs <= 0) {
        logout()
      } else {
        setExpiringSoon(remainingMs <= 5 * 60 * 1000)
      }
    }
    tick()
    const id = window.setInterval(tick, 10_000)
    return () => window.clearInterval(id)
  }, [expiresAt, logout])

  const applyAuth = useCallback((res: AuthResponse) => {
    setAuthToken(res.token)
    setToken(res.token)
    setUser(res.user)
    setExpiresAt(Date.now() + lifetimeMs(res.token))
    return res.user
  }, [])

  const login = useCallback(
    async (email: string, password: string) => {
      const res = await apiFetch<AuthResponse>('/api/v1/auth/login', {
        method: 'POST',
        body: JSON.stringify({ email, password }),
      })
      return applyAuth(res)
    },
    [applyAuth]
  )

  const register = useCallback(
    async (email: string, password: string, displayName: string) => {
      const res = await apiFetch<AuthResponse>('/api/v1/auth/register', {
        method: 'POST',
        body: JSON.stringify({ email, password, displayName }),
      })
      return applyAuth(res)
    },
    [applyAuth]
  )

  const isAdmin = useMemo(
    () => Boolean(user?.assignments.some((a) => a.role === 'ADMIN')),
    [user]
  )
  const isStaff = useMemo(
    () => Boolean(user && user.assignments.length > 0),
    [user]
  )

  const value = useMemo<AuthContextValue>(
    () => ({
      user,
      token,
      expiresAt,
      expiringSoon,
      serverStarting,
      isAdmin,
      isStaff,
      login,
      register,
      logout,
    }),
    [user, token, expiresAt, expiringSoon, serverStarting, isAdmin, isStaff, login, register, logout]
  )

  return <AuthContext.Provider value={value}>{children}</AuthContext.Provider>
}

export function useAuth(): AuthContextValue {
  const ctx = useContext(AuthContext)
  if (!ctx) throw new Error('useAuth must be used inside AuthProvider')
  return ctx
}
