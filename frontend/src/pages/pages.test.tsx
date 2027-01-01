import { render, screen, waitFor, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { MemoryRouter, Route, Routes } from 'react-router-dom'
import { beforeEach, describe, expect, it, vi } from 'vitest'
import { ApiError, session } from '../api/client'
import type { LoginResponse, Page, Review, Role, Transaction } from '../api/types'
import { AuthProvider } from '../auth/AuthContext'
import { ProtectedRoute } from '../auth/ProtectedRoute'
import { Login } from './Login'
import { Reviews } from './Reviews'
import { Transactions } from './Transactions'

vi.mock('../api/client', async (orig) => {
  const actual = await orig<typeof import('../api/client')>()
  return { ...actual, api: vi.fn(), login: vi.fn(), register: vi.fn() }
})
import * as client from '../api/client'

const loginAs = (role: Role): LoginResponse => ({
  accessToken: 'a', tokenType: 'Bearer', expiresIn: 1800,
  user: { id: 'u-1', email: 'alice@fintech.local', role, enabled: true, createdAt: '2026-12-01T10:00:00Z' },
})
const page = <T,>(content: T[]): Page<T> => ({ content, page: 0, size: 10, totalElements: content.length, totalPages: 1 })
const pending: Review = {
  id: 'rev-1', transactionId: 'aaaaaaaa-1111-2222-3333-444444444444', status: 'PENDING', createdAt: '2026-12-20T10:00:00Z',
  assessment: { decision: 'REVIEW', reason: 'HIGH_UNCERTAINTY', probability: 0.61, uncertainty: 0.78, modelVersion: 'riskpulse-29d-v2.0-canonical' },
}

beforeEach(() => {
  vi.mocked(client.api).mockReset()
  vi.mocked(client.login).mockReset()
  vi.mocked(client.register).mockReset()
  session.clear()
})

function renderAt(path: string, role?: Role) {
  if (role) session.set(loginAs(role))
  return render(
    <MemoryRouter initialEntries={[path]}>
      <AuthProvider>
        <Routes>
          <Route path="/login" element={<Login />} />
          <Route path="/" element={<ProtectedRoute><p>home</p></ProtectedRoute>} />
          <Route path="/me" element={<ProtectedRoute><p>my space</p></ProtectedRoute>} />
          <Route path="/reviews" element={<ProtectedRoute roles={['ANALYST']}><Reviews /></ProtectedRoute>} />
          <Route path="/transactions" element={<ProtectedRoute roles={['CLIENT', 'ANALYST']}><Transactions /></ProtectedRoute>} />
        </Routes>
      </AuthProvider>
    </MemoryRouter>,
  )
}

describe('authentication flow', () => {
  it('redirects anonymous users to the login page', () => {
    renderAt('/reviews')
    expect(screen.getByRole('form', { name: /sign in/i })).toBeInTheDocument()
  })

  it('shows a generic message on invalid credentials', async () => {
    vi.mocked(client.login).mockRejectedValueOnce(new ApiError(401, 'Email ou mot de passe incorrect', 'INVALID_CREDENTIALS'))
    renderAt('/login')
    await userEvent.type(screen.getByLabelText('Email'), 'alice@fintech.local')
    await userEvent.type(screen.getByLabelText('Password'), 'wrong')
    await userEvent.click(screen.getByRole('button', { name: /^sign in/i }))
    expect(await screen.findByRole('alert')).toHaveTextContent('Invalid email or password.')
  })

  it('tells the user when the gateway rate limit is hit', async () => {
    vi.mocked(client.login).mockRejectedValueOnce(new ApiError(429, 'Trop de requêtes', 'RATE_LIMITED'))
    renderAt('/login')
    await userEvent.type(screen.getByLabelText('Email'), 'alice@fintech.local')
    await userEvent.type(screen.getByLabelText('Password'), 'pw')
    await userEvent.click(screen.getByRole('button', { name: /^sign in/i }))
    expect(await screen.findByRole('alert')).toHaveTextContent(/too many attempts/i)
  })

  it('registers a client, signs in and opens the client space', async () => {
    vi.mocked(client.register).mockResolvedValueOnce(loginAs('CLIENT').user)
    vi.mocked(client.login).mockImplementationOnce(async () => {
      session.set(loginAs('CLIENT'))
      return session.user!
    })
    renderAt('/login')
    await userEvent.click(screen.getByRole('button', { name: /create an account/i }))
    await userEvent.type(screen.getByLabelText('Email'), 'new@client.test')
    await userEvent.type(screen.getByLabelText('Password'), 'secret123')
    await userEvent.click(screen.getByRole('button', { name: /create my client account/i }))
    expect(await screen.findByText('my space')).toBeInTheDocument()
    expect(client.register).toHaveBeenCalledWith('new@client.test', 'secret123')
  })

  it('checks the password rule before calling the API', async () => {
    renderAt('/login')
    await userEvent.click(screen.getByRole('button', { name: /create an account/i }))
    await userEvent.type(screen.getByLabelText('Email'), 'new@client.test')
    await userEvent.type(screen.getByLabelText('Password'), 'lettersonly')
    await userEvent.click(screen.getByRole('button', { name: /create my client account/i }))
    expect(await screen.findByRole('alert')).toHaveTextContent(/at least one letter and one digit/i)
    expect(client.register).not.toHaveBeenCalled()
  })

  it('keeps clients and admins out of the analyst review queue', () => {
    renderAt('/reviews', 'CLIENT')
    expect(screen.getByText('home')).toBeInTheDocument()
    expect(client.api).not.toHaveBeenCalled()
  })
})

describe('review queue', () => {
  it('lists pending cases with reason, probability, uncertainty and model version', async () => {
    vi.mocked(client.api).mockResolvedValueOnce(page([pending]))
    renderAt('/reviews', 'ANALYST')
    const row = (await screen.findByText('aaaaaaaa…')).closest('tr')!
    expect(within(row).getByText('HIGH UNCERTAINTY')).toBeInTheDocument()
    expect(within(row).getByText('0.6100')).toBeInTheDocument()
    expect(within(row).getByText('0.780')).toBeInTheDocument()
    expect(within(row).getByText('riskpulse-29d-v2.0-canonical')).toBeInTheDocument()
    expect(client.api).toHaveBeenCalledWith('/api/v1/risk/reviews?status=PENDING&page=0&size=10')
  })

  it('approves with a comment (R-03) and reloads the queue', async () => {
    vi.mocked(client.api).mockResolvedValueOnce(page([pending])).mockResolvedValueOnce({}).mockResolvedValueOnce(page([]))
    renderAt('/reviews', 'ANALYST')
    await screen.findByText('aaaaaaaa…')
    await userEvent.type(screen.getByLabelText(/comment for/i), 'customer confirmed by phone')
    await userEvent.click(screen.getByRole('button', { name: 'Approve' }))
    await waitFor(() => expect(client.api).toHaveBeenCalledWith('/api/v1/risk/reviews/rev-1/verdict', {
      method: 'POST', json: { verdict: 'APPROVE', comment: 'customer confirmed by phone' },
    }))
    expect(await screen.findByText('Nothing to review.')).toBeInTheDocument()
  })

  it('requires a comment of at least 5 characters before blocking', async () => {
    vi.mocked(client.api).mockResolvedValueOnce(page([pending]))
    renderAt('/reviews', 'ANALYST')
    await screen.findByText('aaaaaaaa…')
    await userEvent.click(screen.getByRole('button', { name: 'Block' }))
    expect(await screen.findByRole('alert')).toHaveTextContent(/at least 5 characters/i)
    expect(client.api).toHaveBeenCalledTimes(1)
  })

  it('surfaces REVIEW_ALREADY_DONE from the API', async () => {
    vi.mocked(client.api).mockResolvedValueOnce(page([pending])).mockRejectedValueOnce(new ApiError(409, 'Verdict déjà rendu', 'REVIEW_ALREADY_DONE'))
    renderAt('/reviews', 'ANALYST')
    await screen.findByText('aaaaaaaa…')
    await userEvent.type(screen.getByLabelText(/comment for/i), 'looks fraudulent')
    await userEvent.click(screen.getByRole('button', { name: 'Block' }))
    expect(await screen.findByRole('alert')).toHaveTextContent('REVIEW_ALREADY_DONE')
  })
})

describe('transactions', () => {
  const tx: Transaction = {
    id: 'bbbbbbbb-1111-2222-3333-444444444444', reference: 'TX-0001', type: 'DEPOSIT', status: 'UNDER_REVIEW', amount: 239.93,
    currency: 'MAD', method: 'BANK_TRANSFER', createdAt: '2026-12-20T10:00:00Z',
    risk: { decision: 'REVIEW', reason: 'GRAY_ZONE', probability: 0.42, uncertainty: 0.84, modelVersion: 'riskpulse-29d-v2.0-canonical' },
  }

  it('shows the model decision to analysts', async () => {
    vi.mocked(client.api).mockResolvedValueOnce(page([tx]))
    renderAt('/transactions', 'ANALYST')
    const row = (await screen.findByText('TX-0001')).closest('tr')!
    expect(within(row).getByText('GRAY_ZONE')).toBeInTheDocument()
    expect(within(row).getByText('REVIEW')).toBeInTheDocument()
    expect(within(row).getByText('0.4200')).toBeInTheDocument()
  })

  it('hides risk columns from clients', async () => {
    const own: Transaction = { ...tx, risk: undefined }
    vi.mocked(client.api).mockResolvedValueOnce(page([own]))
    renderAt('/transactions', 'CLIENT')
    await screen.findByText('TX-0001')
    expect(screen.queryByText('Model decision')).not.toBeInTheDocument()
    expect(screen.getByRole('heading', { name: 'My transactions' })).toBeInTheDocument()
  })
})
