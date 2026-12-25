import type { ApiErrorBody, LoginResponse, User } from './types'

/** API base URL: empty = same origin (nginx / Vite dev proxy forward /api to the gateway). */
export const API_BASE = (import.meta.env.VITE_API_BASE_URL as string | undefined) ?? ''

const SESSION_KEY = 'rp.session'

export class ApiError extends Error {
  readonly status: number
  readonly code: string | undefined
  readonly details: Array<{ field: string; message: string }>

  constructor(status: number, message: string, code?: string, details: Array<{ field: string; message: string }> = []) {
    super(message)
    this.status = status
    this.code = code
    this.details = details
  }
}

export interface SessionUser extends User {
  expiresAt: number
}

type Listener = (user: SessionUser | null) => void

interface Stored {
  token: string
  user: SessionUser
}

function readStored(): Stored | null {
  try {
    const raw = sessionStorage.getItem(SESSION_KEY)
    if (!raw) return null
    const s = JSON.parse(raw) as Stored
    return s.user.expiresAt > Date.now() ? s : null
  } catch {
    return null
  }
}

/**
 * Session store. The contract issues a 30-minute access token and no refresh token, so the token is kept in
 * sessionStorage (cleared when the tab closes) and dropped at expiry. The page sends a strict CSP, which limits
 * what an injected script could do with it.
 */
export const session = {
  stored: readStored(),
  listeners: new Set<Listener>(),

  get accessToken(): string | null {
    return this.stored && this.stored.user.expiresAt > Date.now() ? this.stored.token : null
  },
  get user(): SessionUser | null {
    return this.accessToken ? (this.stored?.user ?? null) : null
  },
  set(res: LoginResponse) {
    const user: SessionUser = { ...res.user, expiresAt: Date.now() + res.expiresIn * 1000 }
    this.stored = { token: res.accessToken, user }
    sessionStorage.setItem(SESSION_KEY, JSON.stringify(this.stored))
    this.listeners.forEach((l) => l(user))
  },
  clear() {
    this.stored = null
    sessionStorage.removeItem(SESSION_KEY)
    this.listeners.forEach((l) => l(null))
  },
  subscribe(listener: Listener) {
    this.listeners.add(listener)
    return () => {
      this.listeners.delete(listener)
    }
  },
}

async function parseError(res: Response): Promise<ApiError> {
  let message = res.statusText || `HTTP ${res.status}`
  let code: string | undefined
  let details: Array<{ field: string; message: string }> = []
  try {
    const body = (await res.json()) as ApiErrorBody
    message = body.message ?? body.error ?? message
    code = body.code
    details = Array.isArray(body.details) ? body.details : []
  } catch {
    /* non-JSON error body */
  }
  return new ApiError(res.status, message, code, details)
}

export function newIdempotencyKey(): string {
  return crypto.randomUUID()
}

async function rawFetch(path: string, init: RequestInit, token: string | null): Promise<Response> {
  const headers = new Headers(init.headers)
  if (init.body !== undefined && !headers.has('Content-Type')) headers.set('Content-Type', 'application/json')
  headers.set('Accept', 'application/json')
  if (token) headers.set('Authorization', `Bearer ${token}`)
  return fetch(`${API_BASE}${path}`, { ...init, headers })
}

export async function api<T>(
  path: string,
  init: RequestInit & { json?: unknown; idempotencyKey?: string } = {},
): Promise<T> {
  const { json, idempotencyKey, ...rest } = init
  const headers = new Headers(rest.headers)
  if (idempotencyKey) headers.set('Idempotency-Key', idempotencyKey)
  const options: RequestInit = { ...rest, headers, body: json !== undefined ? JSON.stringify(json) : rest.body }
  const res = await rawFetch(path, options, session.accessToken)
  if (res.status === 401 && session.accessToken) session.clear() // expired or revoked: back to the login page
  if (!res.ok) throw await parseError(res)
  if (res.status === 204 || res.status === 202) return undefined as T
  const text = await res.text()
  return (text ? JSON.parse(text) : undefined) as T
}

/** Fetch a binary resource (figures) with the bearer token and return an object URL. */
export async function apiBlobUrl(path: string): Promise<string> {
  const res = await rawFetch(path, {}, session.accessToken)
  if (!res.ok) throw await parseError(res)
  return URL.createObjectURL(await res.blob())
}

export async function login(email: string, password: string): Promise<SessionUser> {
  const res = await rawFetch('/api/v1/auth/login', { method: 'POST', body: JSON.stringify({ email, password }) }, null)
  if (!res.ok) throw await parseError(res)
  const body = (await res.json()) as LoginResponse
  session.set(body)
  return session.user as SessionUser
}

export async function register(email: string, password: string): Promise<User> {
  return api<User>('/api/v1/auth/register', { method: 'POST', json: { email, password } })
}

export function logout(): void {
  session.clear()
}
