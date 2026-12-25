import type { ProblemError } from './types'

const API_BASE = (import.meta.env.VITE_API_BASE_URL ?? '').replace(/\/+$/, '')

let inMemoryToken: string | null = null
let onUnauthorized: (() => void) | null = null
let onColdStart: ((starting: boolean) => void) | null = null

export function setAuthToken(token: string | null) {
  inMemoryToken = token
}

export function getAuthToken(): string | null {
  return inMemoryToken
}

export function setUnauthorizedHandler(fn: (() => void) | null) {
  onUnauthorized = fn
}

export function setColdStartHandler(fn: ((starting: boolean) => void) | null) {
  onColdStart = fn
}

export function newIdempotencyKey(): string {
  if (typeof crypto !== 'undefined' && typeof crypto.randomUUID === 'function') {
    return crypto.randomUUID()
  }
  return `${Date.now()}-${Math.random().toString(36).slice(2)}`
}

export class ApiClientError extends Error {
  readonly status: number
  readonly code: string

  constructor(err: ProblemError) {
    super(err.detail)
    this.status = err.status
    this.code = err.code
  }
}

export function apiUrl(path: string): string {
  return `${API_BASE}${path}`
}

export function wsUrl(): string {
  const configured = (import.meta.env.VITE_WS_URL ?? '').trim()
  if (configured) return configured
  const proto = window.location.protocol === 'https:' ? 'wss:' : 'ws:'
  return `${proto}//${window.location.host}/ws`
}

export async function apiFetch<T>(
  path: string,
  options: RequestInit & { idempotencyKey?: string; allow204?: boolean } = {}
): Promise<T> {
  const headers = new Headers(options.headers)
  if (options.body && !headers.has('Content-Type')) {
    headers.set('Content-Type', 'application/json')
  }
  if (inMemoryToken) {
    headers.set('Authorization', `Bearer ${inMemoryToken}`)
  }
  if (options.idempotencyKey) {
    headers.set('Idempotency-Key', options.idempotencyKey)
  }

  const slowTimer = window.setTimeout(() => {
    onColdStart?.(true)
  }, 5000)

  try {
    const res = await fetch(apiUrl(path), { ...options, headers })
    onColdStart?.(false)

    if (res.status === 204 && options.allow204) {
      return undefined as T
    }

    if (!res.ok) {
      if (res.status === 401 && inMemoryToken) {
        onUnauthorized?.()
      }
      let problem: ProblemError = {
        status: res.status,
        code: 'HTTP_ERROR',
        detail: `Request failed (${res.status})`,
      }
      try {
        const data = await res.json()
        problem = {
          status: res.status,
          code: typeof data.code === 'string' ? data.code : 'HTTP_ERROR',
          detail:
            typeof data.detail === 'string'
              ? data.detail
              : typeof data.title === 'string'
                ? data.title
                : problem.detail,
        }
      } catch {
        // non-JSON error body
      }
      throw new ApiClientError(problem)
    }

    const text = await res.text()
    if (!text) {
      return undefined as T
    }
    return JSON.parse(text) as T
  } catch (err) {
    onColdStart?.(false)
    throw err
  } finally {
    window.clearTimeout(slowTimer)
  }
}

export async function apiFetchWithRetry<T>(path: string, retries = 2): Promise<T> {
  let lastErr: unknown
  for (let i = 0; i <= retries; i++) {
    try {
      return await apiFetch<T>(path)
    } catch (err) {
      lastErr = err
      if (err instanceof ApiClientError && err.status >= 400 && err.status < 500) {
        throw err
      }
      if (i < retries) {
        await new Promise((r) => window.setTimeout(r, 400 * (i + 1)))
      }
    }
  }
  throw lastErr
}
