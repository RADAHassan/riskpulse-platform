import { NavLink, Outlet, useNavigate } from 'react-router-dom'
import type { Role } from '../api/types'
import { useAuth } from '../auth/AuthContext'

/** Navigation follows the gateway rules of the API contract: each role only sees what it may call. */
const links: Array<{ to: string; label: string; roles: Role[] }> = [
  { to: '/', label: 'Dashboard', roles: ['CLIENT', 'ANALYST', 'ADMIN'] },
  { to: '/me', label: 'My accounts', roles: ['CLIENT'] },
  { to: '/transactions', label: 'Transactions', roles: ['CLIENT', 'ANALYST'] },
  { to: '/reviews', label: 'Review queue', roles: ['ANALYST'] },
  { to: '/customers', label: 'Customers', roles: ['ANALYST', 'ADMIN'] },
  { to: '/users', label: 'Users', roles: ['ADMIN'] },
  { to: '/audit', label: 'Audit', roles: ['ADMIN'] },
  { to: '/model', label: 'Model', roles: ['ANALYST', 'ADMIN'] },
  { to: '/visualizations', label: 'Visualizations', roles: ['ANALYST', 'ADMIN'] },
  { to: '/monitoring', label: 'Monitoring', roles: ['ANALYST', 'ADMIN'] },
]

export function Layout() {
  const { user, logout } = useAuth()
  const navigate = useNavigate()

  return (
    <div className="shell">
      <aside className="sidebar">
        <div className="brand">RiskPulse</div>
        <nav aria-label="Main">
          {links.filter((l) => user && l.roles.includes(user.role)).map((l) => (
            <NavLink key={l.to} to={l.to} end={l.to === '/'}>
              {l.label}
            </NavLink>
          ))}
        </nav>
        <div className="who">
          <div className="small">{user?.email}</div>
          <div className="muted small">{user?.role}</div>
          <button
            className="link"
            onClick={() => {
              logout()
              navigate('/login')
            }}
          >
            Sign out
          </button>
        </div>
      </aside>
      <main className="content">
        <Outlet />
      </main>
    </div>
  )
}
