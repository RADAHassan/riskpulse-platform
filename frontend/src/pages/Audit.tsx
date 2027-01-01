import { useState } from 'react'
import { api } from '../api/client'
import type { AuditEvent, Page } from '../api/types'
import { Badge, Card, ErrorNote, Loading, Pager } from '../components/ui'
import { shortId, when } from '../lib/format'
import { useAsync } from '../lib/useAsync'

export function Audit() {
  const [page, setPage] = useState(0)
  const [eventType, setEventType] = useState('')
  const [entityType, setEntityType] = useState('')
  const query = new URLSearchParams({ page: String(page), size: '20', sort: 'occurredAt,desc' })
  if (eventType) query.set('eventType', eventType)
  if (entityType) query.set('entityType', entityType)
  const { data, error, loading, reload } = useAsync(() => api<Page<AuditEvent>>(`/api/v1/audit/events?${query}`), [query.toString()])

  return (
    <>
      <div className="page-head">
        <h1>Audit trail</h1>
        <div className="row">
          <input aria-label="Event type" placeholder="event type (e.g. RISK_DECISION)" value={eventType} onChange={(e) => { setEventType(e.target.value.toUpperCase()); setPage(0) }} />
          <input aria-label="Entity type" placeholder="entity type" value={entityType} onChange={(e) => { setEntityType(e.target.value); setPage(0) }} />
          <button onClick={reload}>Refresh</button>
        </div>
      </div>
      <p className="muted">Append-only journal written by every service through <code>/internal/audit/events</code> (never exposed by the gateway).</p>
      <ErrorNote error={error} />
      <Card>
        {loading && !data ? <Loading what="audit events" /> : (
          <table>
            <thead><tr><th>When</th><th>Event</th><th>Source</th><th>Entity</th><th>Actor</th><th>Outcome</th><th>Correlation</th><th>Details</th></tr></thead>
            <tbody>
              {data?.content.map((e) => (
                <tr key={e.id}>
                  <td>{when(e.occurredAt)}</td>
                  <td>{e.eventType}</td>
                  <td className="small">{e.sourceService ?? '—'}</td>
                  <td className="small">{e.entityType} {shortId(e.entityId)}</td>
                  <td className="small">{e.actorRole} {e.actorId ? shortId(e.actorId) : ''}</td>
                  <td><Badge value={e.outcome} /></td>
                  <td className="small" title={e.correlationId}>{shortId(e.correlationId)}</td>
                  <td className="small"><code>{e.payload ? JSON.stringify(e.payload).slice(0, 120) : ''}</code></td>
                </tr>
              ))}
              {data?.content.length === 0 && <tr><td colSpan={8} className="muted center">No event.</td></tr>}
            </tbody>
          </table>
        )}
        <Pager page={page} totalPages={data?.totalPages ?? 0} onPage={setPage} />
      </Card>
    </>
  )
}
