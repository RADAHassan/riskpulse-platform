import { lazy, Suspense } from 'react'
import { Navigate, Route, Routes } from 'react-router-dom'
import { ProtectedRoute } from './auth/ProtectedRoute'
import { Layout } from './components/Layout'
import { Audit } from './pages/Audit'
import { Customers } from './pages/Customers'
import { Dashboard } from './pages/Dashboard'
import { Login } from './pages/Login'
import { Monitoring } from './pages/Monitoring'
import { MySpace } from './pages/MySpace'
import { Reviews } from './pages/Reviews'
import { Transactions } from './pages/Transactions'
import { Users } from './pages/Users'

// recharts is heavy: only load it when staff open these pages
const Model = lazy(() => import('./pages/Model').then((m) => ({ default: m.Model })))
const Visualizations = lazy(() => import('./pages/Visualizations').then((m) => ({ default: m.Visualizations })))

const lazyPage = (node: React.ReactNode) => <Suspense fallback={<p className="muted">Loading…</p>}>{node}</Suspense>

export function App() {
  return (
    <Routes>
      <Route path="/login" element={<Login />} />
      <Route element={<ProtectedRoute><Layout /></ProtectedRoute>}>
        <Route index element={<Dashboard />} />
        <Route path="me" element={<ProtectedRoute roles={['CLIENT']}><MySpace /></ProtectedRoute>} />
        <Route path="transactions" element={<ProtectedRoute roles={['CLIENT', 'ANALYST']}><Transactions /></ProtectedRoute>} />
        <Route path="reviews" element={<ProtectedRoute roles={['ANALYST']}><Reviews /></ProtectedRoute>} />
        <Route path="customers" element={<ProtectedRoute roles={['ANALYST', 'ADMIN']}><Customers /></ProtectedRoute>} />
        <Route path="users" element={<ProtectedRoute roles={['ADMIN']}><Users /></ProtectedRoute>} />
        <Route path="audit" element={<ProtectedRoute roles={['ADMIN']}><Audit /></ProtectedRoute>} />
        <Route path="model" element={<ProtectedRoute roles={['ANALYST', 'ADMIN']}>{lazyPage(<Model />)}</ProtectedRoute>} />
        <Route path="visualizations" element={<ProtectedRoute roles={['ANALYST', 'ADMIN']}>{lazyPage(<Visualizations />)}</ProtectedRoute>} />
        <Route path="monitoring" element={<ProtectedRoute roles={['ANALYST', 'ADMIN']}><Monitoring /></ProtectedRoute>} />
      </Route>
      <Route path="*" element={<Navigate to="/" replace />} />
    </Routes>
  )
}
