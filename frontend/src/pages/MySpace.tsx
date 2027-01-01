import { useState, type FormEvent } from 'react'
import { api, ApiError, newIdempotencyKey } from '../api/client'
import type { Account, AccountType, Currency, Customer, DemoAmount, Transaction, TxMethod, TxType } from '../api/types'
import { Badge, Card, describeError, ErrorNote, Loading } from '../components/ui'
import { money } from '../lib/format'
import { useAsync } from '../lib/useAsync'

const METHODS: Record<TxType, TxMethod[]> = {
  DEPOSIT: ['CASH', 'CHEQUE', 'BANK_TRANSFER'],
  WITHDRAWAL: ['ATM', 'BRANCH'],
  TRANSFER: ['ONLINE', 'MOBILE'],
}
const PATH: Record<TxType, string> = { DEPOSIT: 'deposits', WITHDRAWAL: 'withdrawals', TRANSFER: 'transfers' }

function ProfileForm({ existing, onSaved }: { existing: Customer | null; onSaved: () => void }) {
  const [form, setForm] = useState({
    firstName: existing?.firstName ?? '', lastName: existing?.lastName ?? '', phone: existing?.phone ?? '',
    birthDate: existing?.birthDate ?? '', address: existing?.address ?? '',
  })
  const [error, setError] = useState<string>()
  const set = (k: keyof typeof form) => (e: { target: { value: string } }) => setForm({ ...form, [k]: e.target.value })

  async function submit(e: FormEvent) {
    e.preventDefault()
    setError(undefined)
    try {
      if (existing) await api('/api/v1/customers/me', { method: 'PUT', json: { phone: form.phone, address: form.address } })
      else await api('/api/v1/customers', { method: 'POST', json: form })
      onSaved()
    } catch (err) {
      setError(describeError(err))
    }
  }

  return (
    <form onSubmit={submit} className="form-grid" aria-label="Customer profile">
      {!existing && (
        <>
          <label>First name<input value={form.firstName} onChange={set('firstName')} required maxLength={100} /></label>
          <label>Last name<input value={form.lastName} onChange={set('lastName')} required maxLength={100} /></label>
          <label>Birth date<input type="date" value={form.birthDate} onChange={set('birthDate')} required /></label>
        </>
      )}
      <label>Phone (international)<input value={form.phone} onChange={set('phone')} required placeholder="+212612345678" pattern="^\+[1-9]\d{7,14}$" /></label>
      <label>Address<input value={form.address} onChange={set('address')} required maxLength={255} /></label>
      <ErrorNote error={error} />
      <button type="submit">{existing ? 'Update contact details' : 'Create my profile'}</button>
    </form>
  )
}

function OperationForm({ accounts, onDone }: { accounts: Account[]; onDone: (tx: Transaction) => void }) {
  const [type, setType] = useState<TxType>('DEPOSIT')
  const [accountId, setAccountId] = useState(accounts[0]?.id ?? '')
  const [method, setMethod] = useState<TxMethod>('CASH')
  const [amount, setAmount] = useState('100.00')
  const [destination, setDestination] = useState('')
  const [description, setDescription] = useState('')
  const [error, setError] = useState<string>()
  const [busy, setBusy] = useState(false)
  const account = accounts.find((a) => a.id === accountId) ?? accounts[0]

  async function submit(e: FormEvent) {
    e.preventDefault()
    if (!account) return
    setError(undefined)
    setBusy(true)
    const common = { amount: Number(amount), currency: account.currency, method, description: description || undefined }
    const body = type === 'TRANSFER'
      ? { ...common, sourceAccountId: account.id, destinationAccountNumber: destination }
      : { ...common, accountId: account.id }
    try {
      onDone(await api<Transaction>(`/api/v1/transactions/${PATH[type]}`, { method: 'POST', json: body, idempotencyKey: newIdempotencyKey() }))
    } catch (err) {
      setError(describeError(err))
    } finally {
      setBusy(false)
    }
  }

  return (
    <form onSubmit={submit} className="form-grid" aria-label="New operation">
      <label>Operation
        <select value={type} onChange={(e) => { const t = e.target.value as TxType; setType(t); setMethod(METHODS[t][0]) }}>
          <option value="DEPOSIT">Deposit</option><option value="WITHDRAWAL">Withdrawal</option><option value="TRANSFER">Transfer</option>
        </select>
      </label>
      <label>{type === 'TRANSFER' ? 'From account' : 'Account'}
        <select value={account?.id} onChange={(e) => setAccountId(e.target.value)}>
          {accounts.map((a) => <option key={a.id} value={a.id}>{a.accountNumber} ({a.type}, {money(a.availableBalance, a.currency)})</option>)}
        </select>
      </label>
      {type === 'TRANSFER' && (
        <label>Destination account number<input value={destination} onChange={(e) => setDestination(e.target.value)} required maxLength={34} /></label>
      )}
      <label>Method
        <select value={method} onChange={(e) => setMethod(e.target.value as TxMethod)}>
          {METHODS[type].map((m) => <option key={m}>{m}</option>)}
        </select>
      </label>
      <label>Amount ({account?.currency})<input type="number" min="0.01" step="0.01" value={amount} onChange={(e) => setAmount(e.target.value)} required /></label>
      <label>Description<input value={description} onChange={(e) => setDescription(e.target.value)} maxLength={140} /></label>
      <ErrorNote error={error} />
      <button type="submit" disabled={busy || !account}>{busy ? 'Sending…' : 'Submit'}</button>
    </form>
  )
}

/**
 * Simulator: deposits whose amounts come from held-out ULB rows (public/demo-amounts.json). ml-service recognises
 * the amount and scores the real row, so the run shows the model's real approve / review / block behaviour.
 */
function Simulator({ account, onDone }: { account: Account; onDone: () => void }) {
  const [count, setCount] = useState(20)
  const [busy, setBusy] = useState(false)
  const [result, setResult] = useState<Record<string, number>>()
  const [error, setError] = useState<string>()

  async function run() {
    setBusy(true)
    setError(undefined)
    setResult(undefined)
    try {
      const rows = (await (await fetch('/demo-amounts.json')).json()) as DemoAmount[]
      const picked = [...rows].sort(() => Math.random() - 0.5).slice(0, count)
      const tally: Record<string, number> = {}
      for (const row of picked) {
        try {
          const tx = await api<Transaction>('/api/v1/transactions/deposits', {
            method: 'POST', idempotencyKey: newIdempotencyKey(),
            json: { accountId: account.id, amount: row.amount, currency: account.currency, method: 'BANK_TRANSFER', description: 'simulator' },
          })
          tally[tx.status] = (tally[tx.status] ?? 0) + 1
        } catch (err) {
          const key = err instanceof ApiError ? (err.code ?? `HTTP ${err.status}`) : 'error'
          tally[key] = (tally[key] ?? 0) + 1
        }
      }
      setResult(tally)
      onDone()
    } catch (err) {
      setError(describeError(err))
    } finally {
      setBusy(false)
    }
  }

  return (
    <div className="row">
      <label>Transactions <input type="number" min={1} max={100} value={count} onChange={(e) => setCount(Math.max(1, Math.min(100, Number(e.target.value))))} /></label>
      <button onClick={run} disabled={busy}>{busy ? 'Running…' : 'Run simulator'}</button>
      <ErrorNote error={error} />
      {result && <span>{Object.entries(result).map(([k, v]) => <span key={k}><Badge value={k} /> {v} </span>)}</span>}
    </div>
  )
}

export function MySpace() {
  const profile = useAsync(async () => {
    try {
      return await api<Customer>('/api/v1/customers/me')
    } catch (err) {
      if (err instanceof ApiError && err.status === 404) return null
      throw err
    }
  }, [])
  const accounts = useAsync(() => (profile.data ? api<Account[]>('/api/v1/customers/me/accounts') : Promise.resolve([] as Account[])), [profile.data?.userId])
  const [openType, setOpenType] = useState<AccountType>('CHECKING')
  const [openCurrency, setOpenCurrency] = useState<Currency>('MAD')
  const [openError, setOpenError] = useState<string>()
  const [last, setLast] = useState<Transaction>()

  if (profile.loading && profile.data === undefined) return <Loading what="your profile" />

  async function openAccount() {
    setOpenError(undefined)
    try {
      await api('/api/v1/customers/me/accounts', { method: 'POST', json: { type: openType, currency: openCurrency } })
      accounts.reload()
    } catch (err) {
      setOpenError(describeError(err))
    }
  }

  return (
    <>
      <h1>My accounts</h1>
      <ErrorNote error={profile.error} />
      <Card title={profile.data ? `Profile · ${profile.data.firstName} ${profile.data.lastName}` : 'Create your customer profile'} actions={profile.data && <Badge value={profile.data.status} />}>
        <ProfileForm key={profile.data?.updatedAt ?? 'new'} existing={profile.data ?? null} onSaved={profile.reload} />
      </Card>
      {profile.data && (
        <>
          <Card title="Accounts">
            <ErrorNote error={accounts.error ?? openError} />
            <table>
              <thead><tr><th>Number</th><th>Type</th><th>Status</th><th className="num">Balance</th><th className="num">Available</th></tr></thead>
              <tbody>
                {accounts.data?.map((a) => (
                  <tr key={a.id}>
                    <td><code>{a.accountNumber}</code></td><td>{a.type}</td><td><Badge value={a.status} /></td>
                    <td className="num">{money(a.balance, a.currency)}</td><td className="num">{money(a.availableBalance, a.currency)}</td>
                  </tr>
                ))}
                {accounts.data?.length === 0 && <tr><td colSpan={5} className="muted center">No account yet.</td></tr>}
              </tbody>
            </table>
            <div className="row">
              <select aria-label="Account type" value={openType} onChange={(e) => setOpenType(e.target.value as AccountType)}><option>CHECKING</option><option>SAVINGS</option></select>
              <select aria-label="Currency" value={openCurrency} onChange={(e) => setOpenCurrency(e.target.value as Currency)}><option>MAD</option><option>EUR</option><option>USD</option></select>
              <button onClick={openAccount}>Open an account</button>
            </div>
          </Card>
          {!!accounts.data?.length && (
            <>
              <Card title="New operation">
                <OperationForm accounts={accounts.data} onDone={(tx) => { setLast(tx); accounts.reload() }} />
                {last && <p>Last operation: {last.type} {money(last.amount, last.currency)} → <Badge value={last.status} /></p>}
              </Card>
              <Card title="Simulator">
                <p className="muted small">Sends deposits whose amounts come from held-out rows of the ULB dataset. Statuses show the model at work: APPROVED, UNDER REVIEW (analyst decides) or BLOCKED.</p>
                <Simulator account={accounts.data[0]} onDone={accounts.reload} />
              </Card>
            </>
          )}
        </>
      )}
    </>
  )
}
