import { createContext, useCallback, useContext, useEffect, useMemo, useState, type ReactNode } from 'react'
import { login as apiLogin, logout as apiLogout, session, type SessionUser } from '../api/client'
import type { Role } from '../api/types'

interface AuthState {
  user: SessionUser | null
  login: (email: string, password: string) => Promise<SessionUser>
  logout: () => void
  hasRole: (...roles: Role[]) => boolean
}

const AuthContext = createContext<AuthState | null>(null)

export function AuthProvider({ children }: { children: ReactNode }) {
  const [user, setUser] = useState<SessionUser | null>(session.user)

  useEffect(() => {
    const unsubscribe = session.subscribe(setUser)
    // drop the session when the 30-minute token expires
    const timer = window.setInterval(() => {
      if (session.stored && !session.accessToken) session.clear()
    }, 30_000)
    return () => {
      unsubscribe()
      window.clearInterval(timer)
    }
  }, [])

  const login = useCallback((email: string, password: string) => apiLogin(email, password), [])
  const logout = useCallback(() => apiLogout(), [])

  const value = useMemo<AuthState>(
    () => ({ user, login, logout, hasRole: (...roles: Role[]) => user !== null && roles.includes(user.role) }),
    [user, login, logout],
  )
  return <AuthContext.Provider value={value}>{children}</AuthContext.Provider>
}

export function useAuth(): AuthState {
  const ctx = useContext(AuthContext)
  if (!ctx) throw new Error('useAuth must be used inside <AuthProvider>')
  return ctx
}
