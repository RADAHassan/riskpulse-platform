import { Link } from 'react-router-dom'
import { api, ApiError } from '../api/client'
import type { Account, AuditEvent, Customer, ModelInfo, Page, Transaction, TxStatus, User } from '../api/types'
import { useAuth } from '../auth/AuthContext'
import { Card, ErrorNote, Kpi, Loading } from '../components/ui'
import { money, pct } from '../lib/format'
import { useAsync } from '../lib/useAsync'

const STATUSES: TxStatus[] = ['APPROVED', 'UNDER_REVIEW', 'BLOCKED', 'PENDING', 'FAILED']
const count = async (path: string) => (await api<Page<unknown>>(path)).totalElements

/** Model info is optional on the dashboard: ml-service may be down (the platform then routes to review). */
const modelInfo = () => api<ModelInfo>('/api/v1/ml/model/info').catch(() => null)

function ModelCard({ model }: { model: ModelInfo | null }) {
  if (!model) return <Card title="Served model"><p className="muted">ml-service is not reachable: every new transaction goes to human review.</p></Card>
  return (
    <Card title="Served model">
      <dl className="grid">
        <dt>Version</dt><dd>{model.model_version}</dd>
        <dt>Registry</dt><dd>v{model.registry_version ?? '—'} ({model.alias ?? 'no alias'}) via {model.model_source}</dd>
        <dt>Loaded</dt><dd>{model.loaded_at}</dd>
      </dl>
    </Card>
  )
}

function AnalystDashboard() {
  const { data, error, loading, reload } = useAsync(async () => {
    const counts = await Promise.all(STATUSES.map((s) => count(`/api/v1/transactions?status=${s}&size=1`)))
    const [total, pending, model] = await Promise.all([
      count('/api/v1/transactions?size=1'),
      count('/api/v1/risk/reviews?status=PENDING&size=1'),
      modelInfo(),
    ])
    return { byStatus: Object.fromEntries(STATUSES.map((s, i) => [s, counts[i]])) as Record<TxStatus, number>, total, pending, model }
  }, [])
  if (loading && !data) return <Loading what="dashboard" />
  const decided = data ? data.byStatus.APPROVED + data.byStatus.UNDER_REVIEW + data.byStatus.BLOCKED : 0
  return (
    <>
      <div className="page-head"><h1>Risk overview</h1><button onClick={reload}>Refresh</button></div>
      <ErrorNote error={error} />
      {data && (
        <>
          <div className="kpis">
            <Kpi label="Transactions" value={data.total} />
            <Kpi label="Approved" value={data.byStatus.APPROVED} tone="ok" />
            <Kpi label="Under human review" value={data.byStatus.UNDER_REVIEW} hint={`${pct(decided ? data.byStatus.UNDER_REVIEW / decided : null)} of decisions`} tone="warn" />
            <Kpi label="Blocked" value={data.byStatus.BLOCKED} tone="bad" />
            <Kpi label="Pending reviews" value={data.pending} tone={data.pending > 0 ? 'warn' : 'ok'} />
            <Kpi label="Failed" value={data.byStatus.FAILED} hint="business rule or dependency" />
          </div>
          <ModelCard model={data.model} />
          {data.pending > 0 && (
            <Card><p>{data.pending} case(s) wait for an analyst. <Link to="/reviews">Open the review queue →</Link></p></Card>
          )}
          <Card title="Decision rule (risk-service)">
            <p className="muted small">
              probability &lt; 0.20 and low uncertainty → APPROVE · probability ≥ 0.85 and low uncertainty → BLOCK ·
              uncertainty ≥ 0.30, grey zone or ml-service unavailable → REVIEW by an analyst. An uncertain prediction is never blocked automatically.
            </p>
          </Card>
        </>
      )}
    </>
  )
}

function AdminDashboard() {
  const { data, error, loading, reload } = useAsync(async () => {
    const [users, customers, events, model] = await Promise.all([
      api<Page<User>>('/api/v1/auth/users?size=1').then((p) => p.totalElements),
      api<Page<Customer>>('/api/v1/customers?size=1').then((p) => p.totalElements),
      api<Page<AuditEvent>>('/api/v1/audit/events?size=1').then((p) => p.totalElements),
      modelInfo(),
    ])
    return { users, customers, events, model }
  }, [])
  if (loading && !data) return <Loading what="dashboard" />
  return (
    <>
      <div className="page-head"><h1>Administration</h1><button onClick={reload}>Refresh</button></div>
      <ErrorNote error={error} />
      {data && (
        <>
          <div className="kpis">
            <Kpi label="Users" value={data.users} />
            <Kpi label="Customer profiles" value={data.customers} />
            <Kpi label="Audit events" value={data.events} />
          </div>
          <ModelCard model={data.model} />
        </>
      )}
    </>
  )
}

function ClientDashboard() {
  const { data, error, loading } = useAsync(async () => {
    try {
      const [accounts, recent] = await Promise.all([
        api<Account[]>('/api/v1/customers/me/accounts'),
        api<Page<Transaction>>('/api/v1/transactions?size=5'),
      ])
      return { accounts, recent, profile: true }
    } catch (err) {
      if (err instanceof ApiError && (err.status === 404 || err.code === 'PROFILE_REQUIRED')) return { accounts: [], recent: null, profile: false }
      throw err
    }
  }, [])
  if (loading && !data) return <Loading what="your accounts" />
  return (
    <>
      <h1>Welcome</h1>
      <ErrorNote error={error} />
      {data && !data.profile && <Card><p>Create your customer profile to open an account. <Link to="/me">Get started →</Link></p></Card>}
      {data?.profile && (
        <div className="kpis">
          {data.accounts.map((a) => (
            <Kpi key={a.id} label={`${a.type} ${a.accountNumber}`} value={money(a.balance, a.currency)} hint={`available ${money(a.availableBalance, a.currency)} · ${a.status}`} />
          ))}
          <Kpi label="Transactions" value={data.recent?.totalElements ?? 0} />
        </div>
      )}
      {data?.profile && <p><Link to="/me">Manage accounts and operations →</Link></p>}
    </>
  )
}

export function Dashboard() {
  const { user } = useAuth()
  if (user?.role === 'ANALYST') return <AnalystDashboard />
  if (user?.role === 'ADMIN') return <AdminDashboard />
  return <ClientDashboard />
}
