export const shortId = (id: string | null | undefined): string => (id ? `${id.slice(0, 8)}…` : '—')

export const money = (amount: number | null | undefined, currency = 'MAD'): string =>
  amount === null || amount === undefined ? '—' : new Intl.NumberFormat('fr-FR', { style: 'currency', currency }).format(amount)

export const pct = (value: number | null | undefined, digits = 1): string =>
  value === null || value === undefined ? '—' : `${(value * 100).toFixed(digits)} %`

export const num = (value: number | null | undefined, digits = 4): string =>
  value === null || value === undefined ? '—' : value.toFixed(digits)

export const when = (iso: string | null | undefined): string =>
  iso ? new Date(iso).toLocaleString('en-GB', { dateStyle: 'short', timeStyle: 'medium' }) : '—'
