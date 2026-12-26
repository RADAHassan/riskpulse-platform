import { useState } from 'react'
import { api } from '../api/client'
import type { Page, Transaction, TxStatus, TxType } from '../api/types'
import { useAuth } from '../auth/AuthContext'
import { Badge, Card, ErrorNote, Loading, Pager, UncertaintyBar } from '../components/ui'
import { money, num, shortId, when } from '../lib/format'
import { useAsync } from '../lib/useAsync'

const STATUSES: Array<TxStatus | ''> = ['', 'PENDING', 'APPROVED', 'UNDER_REVIEW', 'BLOCKED', 'FAILED']
const TYPES: Array<TxType | ''> = ['', 'DEPOSIT', 'WITHDRAWAL', 'TRANSFER']

export function Transactions() {
  const { hasRole } = useAuth()
  const analyst = hasRole('ANALYST')
  const [page, setPage] = useState(0)
  const [status, setStatus] = useState<TxStatus | ''>('')
  const [type, setType] = useState<TxType | ''>('')
  const query = new URLSearchParams({ page: String(page), size: '15', sort: 'createdAt,desc' })
  if (status) query.set('status', status)
  if (type) query.set('type', type)
  const { data, error, loading, reload } = useAsync(() => api<Page<Transaction>>(`/api/v1/transactions?${query}`), [query.toString()])

  return (
    <>
      <div className="page-head">
        <h1>{analyst ? 'All transactions' : 'My transactions'}</h1>
        <div className="row">
          <select aria-label="Status" value={status} onChange={(e) => { setStatus(e.target.value as TxStatus | ''); setPage(0) }}>
            {STATUSES.map((s) => <option key={s} value={s}>{s || 'any status'}</option>)}
          </select>
          <select aria-label="Type" value={type} onChange={(e) => { setType(e.target.value as TxType | ''); setPage(0) }}>
            {TYPES.map((t) => <option key={t} value={t}>{t || 'any type'}</option>)}
          </select>
          <button onClick={reload}>Refresh</button>
        </div>
      </div>
      <ErrorNote error={error} />
      <Card>
        {loading && !data ? <Loading what="transactions" /> : (
          <table>
            <thead>
              <tr>
                <th>Reference</th><th>Type</th><th>Method</th><th className="num">Amount</th><th>Status</th>
                {analyst && <><th>Model decision</th><th>P(fraud)</th><th>Uncertainty</th><th>Model</th></>}
                <th>Created</th>
              </tr>
            </thead>
            <tbody>
              {data?.content.map((t) => (
                <tr key={t.id}>
                  <td title={t.id}>{t.reference ?? shortId(t.id)}</td>
                  <td>{t.type}</td>
                  <td className="small">{t.method}</td>
                  <td className="num">{money(t.amount, t.currency)}</td>
                  <td><Badge value={t.status} /></td>
                  {analyst && (
                    <>
                      <td>{t.risk ? <><Badge value={t.risk.decision} /> <span className="muted small">{t.risk.reason}</span></> : '—'}</td>
                      <td className="num">{num(t.risk?.probability)}</td>
                      <td><UncertaintyBar value={t.risk?.uncertainty} /></td>
                      <td className="small">{t.risk?.modelVersion ?? '—'}</td>
                    </>
                  )}
                  <td>{when(t.createdAt)}</td>
                </tr>
              ))}
              {data?.content.length === 0 && <tr><td colSpan={analyst ? 10 : 6} className="muted center">No transaction.</td></tr>}
            </tbody>
          </table>
        )}
        <Pager page={page} totalPages={data?.totalPages ?? 0} onPage={setPage} />
      </Card>
    </>
  )
}
