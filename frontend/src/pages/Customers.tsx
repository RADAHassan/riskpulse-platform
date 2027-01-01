import { useState } from 'react'
import { api } from '../api/client'
import type { Customer, CustomerStatus, Page } from '../api/types'
import { useAuth } from '../auth/AuthContext'
import { Badge, Card, describeError, ErrorNote, Loading, Pager } from '../components/ui'
import { shortId, when } from '../lib/format'
import { useAsync } from '../lib/useAsync'

export function Customers() {
  const { hasRole } = useAuth()
  const admin = hasRole('ADMIN')
  const [page, setPage] = useState(0)
  const { data, error, loading, reload } = useAsync(() => api<Page<Customer>>(`/api/v1/customers?page=${page}&size=15`), [page])
  const [actionError, setActionError] = useState<string>()

  async function changeStatus(userId: string, status: CustomerStatus) {
    const reason = window.prompt(`Reason for ${status} (kept in the audit trail)`) ?? ''
    setActionError(undefined)
    try {
      await api(`/api/v1/customers/${userId}/status`, { method: 'PATCH', json: { status, reason: reason || undefined } })
      reload()
    } catch (err) {
      setActionError(describeError(err))
    }
  }

  return (
    <>
      <div className="page-head"><h1>Customers</h1><button onClick={reload}>Refresh</button></div>
      <ErrorNote error={error ?? actionError} />
      <Card>
        {loading && !data ? <Loading what="customers" /> : (
          <table>
            <thead><tr><th>User</th><th>Name</th><th>Email</th><th>Phone</th><th>Status</th><th>Since</th>{admin && <th>Action</th>}</tr></thead>
            <tbody>
              {data?.content.map((c) => (
                <tr key={c.userId}>
                  <td title={c.userId}>{shortId(c.userId)}</td>
                  <td>{c.firstName} {c.lastName}</td>
                  <td>{c.email}</td>
                  <td>{c.phone}</td>
                  <td><Badge value={c.status} /></td>
                  <td>{when(c.createdAt)}</td>
                  {admin && (
                    <td className="row">
                      {c.status !== 'ACTIVE' && c.status !== 'CLOSED' && <button className="ok" onClick={() => changeStatus(c.userId, 'ACTIVE')}>Reactivate</button>}
                      {c.status === 'ACTIVE' && <button onClick={() => changeStatus(c.userId, 'SUSPENDED')}>Suspend</button>}
                      {c.status !== 'CLOSED' && <button className="bad" onClick={() => changeStatus(c.userId, 'CLOSED')}>Close</button>}
                    </td>
                  )}
                </tr>
              ))}
              {data?.content.length === 0 && <tr><td colSpan={admin ? 7 : 6} className="muted center">No customer profile yet.</td></tr>}
            </tbody>
          </table>
        )}
        <Pager page={page} totalPages={data?.totalPages ?? 0} onPage={setPage} />
      </Card>
    </>
  )
}
