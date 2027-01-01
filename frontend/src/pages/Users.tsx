import { useState, type FormEvent } from 'react'
import { api } from '../api/client'
import type { Page, User } from '../api/types'
import { useAuth } from '../auth/AuthContext'
import { Badge, Card, describeError, ErrorNote, Loading, Pager } from '../components/ui'
import { when } from '../lib/format'
import { useAsync } from '../lib/useAsync'

export function Users() {
  const { user: me } = useAuth()
  const [page, setPage] = useState(0)
  const { data, error, loading, reload } = useAsync(() => api<Page<User>>(`/api/v1/auth/users?page=${page}&size=15`), [page])
  const [form, setForm] = useState({ email: '', role: 'ANALYST' as 'ANALYST' | 'ADMIN', temporaryPassword: '' })
  const [actionError, setActionError] = useState<string>()

  async function create(e: FormEvent) {
    e.preventDefault()
    setActionError(undefined)
    try {
      await api('/api/v1/auth/users', { method: 'POST', json: form })
      setForm({ ...form, email: '', temporaryPassword: '' })
      reload()
    } catch (err) {
      setActionError(describeError(err))
    }
  }

  async function toggle(u: User) {
    setActionError(undefined)
    try {
      await api(`/api/v1/auth/users/${u.id}`, { method: 'PATCH', json: { enabled: !u.enabled } })
      reload()
    } catch (err) {
      setActionError(describeError(err))
    }
  }

  return (
    <>
      <div className="page-head"><h1>Users</h1><button onClick={reload}>Refresh</button></div>
      <ErrorNote error={error ?? actionError} />
      <Card title="Create a staff account">
        <form onSubmit={create} className="row" aria-label="Create staff account">
          <input type="email" aria-label="Email" placeholder="email" required maxLength={255} value={form.email} onChange={(e) => setForm({ ...form, email: e.target.value })} />
          <select aria-label="Role" value={form.role} onChange={(e) => setForm({ ...form, role: e.target.value as 'ANALYST' | 'ADMIN' })}><option>ANALYST</option><option>ADMIN</option></select>
          <input type="password" aria-label="Temporary password" placeholder="temporary password" required minLength={8} maxLength={72} value={form.temporaryPassword} onChange={(e) => setForm({ ...form, temporaryPassword: e.target.value })} />
          <button type="submit">Create</button>
        </form>
      </Card>
      <Card>
        {loading && !data ? <Loading what="users" /> : (
          <table>
            <thead><tr><th>Email</th><th>Role</th><th>Enabled</th><th>Created</th><th>Action</th></tr></thead>
            <tbody>
              {data?.content.map((u) => (
                <tr key={u.id}>
                  <td>{u.email}</td>
                  <td><Badge value={u.role} /></td>
                  <td>{u.enabled ? 'yes' : 'no'}</td>
                  <td>{when(u.createdAt)}</td>
                  <td>{u.id !== me?.id && <button onClick={() => toggle(u)}>{u.enabled ? 'Disable' : 'Enable'}</button>}</td>
                </tr>
              ))}
            </tbody>
          </table>
        )}
        <Pager page={page} totalPages={data?.totalPages ?? 0} onPage={setPage} />
      </Card>
    </>
  )
}
