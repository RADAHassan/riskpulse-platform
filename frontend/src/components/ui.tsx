import type { ReactNode } from 'react'
import { ApiError } from '../api/client'

const tone: Record<string, string> = {
  APPROVE: 'ok', APPROVED: 'ok', OPEN: 'ok', ACTIVE: 'ok', DONE: 'ok', SUCCESS: 'ok', LOW_RISK: 'ok',
  REVIEW: 'warn', UNDER_REVIEW: 'warn', PENDING: 'warn', GRAY_ZONE: 'warn', HIGH_UNCERTAINTY: 'warn',
  ML_UNAVAILABLE: 'warn', FROZEN: 'warn', SUSPENDED: 'warn',
  BLOCK: 'bad', BLOCKED: 'bad', FAILED: 'bad', CLOSED: 'bad', FAILURE: 'bad', HIGH_RISK: 'bad',
}

export function Badge({ value }: { value: string | null | undefined }) {
  if (!value) return <span className="badge muted">—</span>
  return <span className={`badge ${tone[value] ?? 'muted'}`}>{value.replaceAll('_', ' ')}</span>
}

/** Human-readable message for a failed call (contract error format: code + message + field details). */
export function describeError(err: unknown, fallback = 'Request failed'): string {
  if (err instanceof ApiError) {
    const fields = err.details.map((d) => `${d.field}: ${d.message}`).join('; ')
    return [err.code, err.message, fields].filter(Boolean).join(' — ')
  }
  return err instanceof Error ? err.message : fallback
}

export function Card({ title, children, actions }: { title?: string; children: ReactNode; actions?: ReactNode }) {
  return (
    <section className="card">
      {(title || actions) && (
        <header className="card-head">
          {title && <h2>{title}</h2>}
          {actions}
        </header>
      )}
      {children}
    </section>
  )
}

export function Kpi({ label, value, hint, tone }: { label: string; value: ReactNode; hint?: string; tone?: 'ok' | 'warn' | 'bad' }) {
  return (
    <div className={`kpi ${tone ?? ''}`}>
      <div className="kpi-value">{value}</div>
      <div className="kpi-label">{label}</div>
      {hint && <div className="kpi-hint">{hint}</div>}
    </div>
  )
}

export function Loading({ what = 'data' }: { what?: string }) {
  return <p className="muted" role="status">Loading {what}…</p>
}

export function ErrorNote({ error }: { error?: string }) {
  return error ? <p className="error" role="alert">{error}</p> : null
}

export function UncertaintyBar({ value }: { value: number | null | undefined }) {
  if (value === null || value === undefined) return <span className="muted">—</span>
  const tone = value >= 0.25 ? 'bad' : value >= 0.05 ? 'warn' : 'ok'
  return (
    <span className="ubar" title={`uncertainty ${value.toFixed(3)}`}>
      <span className={`ubar-fill ${tone}`} style={{ width: `${Math.min(100, value * 100)}%` }} />
      <span className="ubar-text">{value.toFixed(3)}</span>
    </span>
  )
}

export function Pager({ page, totalPages, onPage }: { page: number; totalPages: number; onPage: (p: number) => void }) {
  if (totalPages <= 1) return null
  return (
    <nav className="pager" aria-label="Pagination">
      <button onClick={() => onPage(page - 1)} disabled={page <= 0}>‹ Prev</button>
      <span>Page {page + 1} / {totalPages}</span>
      <button onClick={() => onPage(page + 1)} disabled={page + 1 >= totalPages}>Next ›</button>
    </nav>
  )
}
