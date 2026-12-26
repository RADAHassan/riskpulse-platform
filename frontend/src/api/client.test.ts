import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { ApiError, api, login, logout, session } from './client'
import type { LoginResponse, Role } from './types'

const loginBody = (token: string, role: Role = 'ANALYST', expiresIn = 1800): LoginResponse => ({
  accessToken: token, tokenType: 'Bearer', expiresIn,
  user: { id: 'u-1', email: 'alice@fintech.local', role, enabled: true, createdAt: '2026-12-01T10:00:00Z' },
})
const json = (status: number, body: unknown) =>
  new Response(JSON.stringify(body), { status, headers: { 'Content-Type': 'application/json' } })

describe('api client', () => {
  const fetchMock = vi.fn()

  beforeEach(() => {
    session.clear()
    fetchMock.mockReset()
    vi.stubGlobal('fetch', fetchMock)
  })
  afterEach(() => vi.unstubAllGlobals())

  it('logs in with email and password (contract A-02) and keeps the session in sessionStorage only', async () => {
    fetchMock.mockResolvedValueOnce(json(200, loginBody('a1')))
    const user = await login('alice@fintech.local', 'pw')
    expect(fetchMock.mock.calls[0][0]).toBe('/api/v1/auth/login')
    expect(JSON.parse(fetchMock.mock.calls[0][1].body as string)).toEqual({ email: 'alice@fintech.local', password: 'pw' })
    expect(user.role).toBe('ANALYST')
    expect(session.accessToken).toBe('a1')
    expect(sessionStorage.getItem('rp.session')).toContain('a1')
    expect(localStorage.length).toBe(0)
  })

  it('sends the bearer token and the idempotency key', async () => {
    session.set(loginBody('a1', 'CLIENT'))
    fetchMock.mockResolvedValueOnce(json(201, { id: 't1' }))
    await api('/api/v1/transactions/deposits', { method: 'POST', json: { amount: 1 }, idempotencyKey: 'k-1' })
    const headers = fetchMock.mock.calls[0][1].headers as Headers
    expect(headers.get('Authorization')).toBe('Bearer a1')
    expect(headers.get('Idempotency-Key')).toBe('k-1')
    expect(headers.get('Content-Type')).toBe('application/json')
  })

  it('treats an expired token as signed out', () => {
    session.set(loginBody('a1', 'ADMIN', -1))
    expect(session.accessToken).toBeNull()
    expect(session.user).toBeNull()
  })

  it('clears the session on 401', async () => {
    session.set(loginBody('a1'))
    fetchMock.mockResolvedValueOnce(json(401, { status: 401, code: 'TOKEN_EXPIRED', message: 'Jeton expiré' }))
    await expect(api('/api/v1/transactions')).rejects.toMatchObject({ status: 401, code: 'TOKEN_EXPIRED' })
    expect(session.user).toBeNull()
  })

  it('maps the contract error format (code, message, details)', async () => {
    session.set(loginBody('a1'))
    fetchMock.mockResolvedValueOnce(json(400, {
      status: 400, code: 'VALIDATION_ERROR', message: 'Requête invalide', details: [{ field: 'amount', message: 'must be positive' }],
    }))
    const err = (await api('/api/v1/x').catch((e: unknown) => e)) as ApiError
    expect(err).toBeInstanceOf(ApiError)
    expect(err.code).toBe('VALIDATION_ERROR')
    expect(err.details[0].field).toBe('amount')
  })

  it('logout forgets the session', () => {
    session.set(loginBody('a1'))
    logout()
    expect(session.accessToken).toBeNull()
    expect(sessionStorage.getItem('rp.session')).toBeNull()
  })
})
