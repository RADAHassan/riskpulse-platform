import { useState } from 'react'
import { api } from '../api/client'
import type { Page, Review, ReviewStatus } from '../api/types'
import { Badge, Card, describeError, ErrorNote, Loading, Pager, UncertaintyBar } from '../components/ui'
import { num, shortId, when } from '../lib/format'
import { useAsync } from '../lib/useAsync'

export function Reviews() {
  const [page, setPage] = useState(0)
  const [status, setStatus] = useState<ReviewStatus>('PENDING')
  const { data, error, loading, reload } = useAsync(
    () => api<Page<Review>>(`/api/v1/risk/reviews?status=${status}&page=${page}&size=10`),
    [status, page],
  )
  const [comments, setComments] = useState<Record<string, string>>({})
  const [actionError, setActionError] = useState<string>()
  const [busyId, setBusyId] = useState<string>()

  async function decide(id: string, verdict: 'APPROVE' | 'BLOCK') {
    const comment = (comments[id] ?? '').trim()
    if (comment.length < 5) {
      setActionError('A comment of at least 5 characters is required (it is kept in the audit trail).')
      return
    }
    setBusyId(id)
    setActionError(undefined)
    try {
      await api(`/api/v1/risk/reviews/${id}/verdict`, { method: 'POST', json: { verdict, comment } })
      reload()
    } catch (err) {
      setActionError(describeError(err, 'Could not record the verdict'))
    } finally {
      setBusyId(undefined)
    }
  }

  return (
    <>
      <div className="page-head">
        <h1>Human review queue</h1>
        <div className="row">
          <select aria-label="Review status" value={status} onChange={(e) => { setStatus(e.target.value as ReviewStatus); setPage(0) }}>
            <option>PENDING</option><option>DONE</option>
          </select>
          <button onClick={reload}>Refresh</button>
        </div>
      </div>
      <p className="muted">
        Uncertain, grey-zone and fallback predictions are never blocked automatically: an analyst decides here (oldest first). Verdicts are applied to the transaction and audited.
      </p>
      <ErrorNote error={error ?? actionError} />
      <Card>
        {loading && !data ? <Loading what="review cases" /> : (
          <table>
            <thead>
              <tr><th>Transaction</th><th>Reason</th><th>P(fraud)</th><th>Uncertainty</th><th>Model</th><th>Created</th><th>{status === 'PENDING' ? 'Verdict' : 'Outcome'}</th></tr>
            </thead>
            <tbody>
              {data?.content.map((r) => (
                <tr key={r.id}>
                  <td title={r.transactionId}>{shortId(r.transactionId)}</td>
                  <td><Badge value={r.assessment.reason} /></td>
                  <td className="num">{num(r.assessment.probability)}</td>
                  <td><UncertaintyBar value={r.assessment.uncertainty} /></td>
                  <td className="small">{r.assessment.modelVersion}</td>
                  <td>{when(r.createdAt)}</td>
                  <td>
                    {r.status === 'PENDING' ? (
                      <div className="row">
                        <input aria-label={`Comment for ${shortId(r.transactionId)}`} placeholder="comment (5-500 chars)" maxLength={500} value={comments[r.id] ?? ''} onChange={(e) => setComments({ ...comments, [r.id]: e.target.value })} />
                        <button className="ok" disabled={busyId === r.id} onClick={() => decide(r.id, 'APPROVE')}>Approve</button>
                        <button className="bad" disabled={busyId === r.id} onClick={() => decide(r.id, 'BLOCK')}>Block</button>
                      </div>
                    ) : (
                      <span><Badge value={r.verdict} /> <span className="muted small">{r.comment} · {when(r.reviewedAt)}</span></span>
                    )}
                  </td>
                </tr>
              ))}
              {data?.content.length === 0 && <tr><td colSpan={7} className="muted center">Nothing to review.</td></tr>}
            </tbody>
          </table>
        )}
        <Pager page={page} totalPages={data?.totalPages ?? 0} onPage={setPage} />
      </Card>
    </>
  )
}
