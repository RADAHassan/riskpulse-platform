import { useState, type FormEvent } from 'react'
import { Navigate, useLocation } from 'react-router-dom'
import { ApiError, register } from '../api/client'
import { useAuth } from '../auth/AuthContext'
import { describeError, ErrorNote } from '../components/ui'

const PASSWORD_RULE = /^(?=.*[A-Za-z])(?=.*\d).{8,72}$/

export function Login() {
  const { user, login } = useAuth()
  const location = useLocation()
  const [mode, setMode] = useState<'login' | 'register'>('login')
  const [email, setEmail] = useState('')
  const [password, setPassword] = useState('')
  const [error, setError] = useState<string>()
  const [busy, setBusy] = useState(false)
  const from = (location.state as { from?: string } | null)?.from ?? '/'
  const [dest, setDest] = useState(from)

  // a new client goes straight to the profile / account page
  if (user) return <Navigate to={dest} replace />

  async function submit(e: FormEvent) {
    e.preventDefault()
    setError(undefined)
    if (mode === 'register' && !PASSWORD_RULE.test(password)) {
      setError('Password: 8 to 72 characters, at least one letter and one digit.')
      return
    }
    setBusy(true)
    setDest(mode === 'register' ? '/me' : from)
    try {
      if (mode === 'register') await register(email, password)
      await login(email, password)
    } catch (err) {
      if (err instanceof ApiError && err.status === 429) setError('Too many attempts. Please wait a minute.')
      else if (err instanceof ApiError && err.code === 'INVALID_CREDENTIALS') setError('Invalid email or password.')
      else if (err instanceof ApiError && err.code === 'EMAIL_ALREADY_USED') setError('This email is already registered.')
      else setError(describeError(err, 'Sign-in failed. Please try again.'))
    } finally {
      setBusy(false)
    }
  }

  return (
    <div className="login">
      <form onSubmit={submit} className="card" aria-label={mode === 'login' ? 'Sign in' : 'Create an account'}>
        <h1>RiskPulse</h1>
        <p className="muted">Fraud risk &amp; human-review platform</p>
        <label>
          Email
          <input type="email" value={email} onChange={(e) => setEmail(e.target.value)} autoComplete="email" required maxLength={255} />
        </label>
        <label>
          Password
          <input
            type="password"
            value={password}
            onChange={(e) => setPassword(e.target.value)}
            autoComplete={mode === 'login' ? 'current-password' : 'new-password'}
            required
            maxLength={72}
          />
        </label>
        <ErrorNote error={error} />
        <button type="submit" disabled={busy}>
          {busy ? 'Please wait…' : mode === 'login' ? 'Sign in' : 'Create my client account'}
        </button>
        <button type="button" className="link" onClick={() => { setMode(mode === 'login' ? 'register' : 'login'); setError(undefined) }}>
          {mode === 'login' ? 'New client? Create an account' : 'Already registered? Sign in'}
        </button>
      </form>
    </div>
  )
}
