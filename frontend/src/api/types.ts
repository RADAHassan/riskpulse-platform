/** Types of the team API contract (docs/architecture/api-documentation, /api/v1/**). */

export type Role = 'CLIENT' | 'ANALYST' | 'ADMIN'
export type RiskDecision = 'APPROVE' | 'BLOCK' | 'REVIEW'
export type TxStatus = 'PENDING' | 'APPROVED' | 'BLOCKED' | 'UNDER_REVIEW' | 'FAILED'
export type TxType = 'TRANSFER' | 'WITHDRAWAL' | 'DEPOSIT'
export type TxMethod = 'CASH' | 'CHEQUE' | 'BANK_TRANSFER' | 'ATM' | 'BRANCH' | 'ONLINE' | 'MOBILE'
export type Currency = 'MAD' | 'EUR' | 'USD'
export type AccountType = 'CHECKING' | 'SAVINGS'
export type AccountStatus = 'OPEN' | 'FROZEN' | 'CLOSED'
export type CustomerStatus = 'ACTIVE' | 'SUSPENDED' | 'CLOSED'
export type ReviewStatus = 'PENDING' | 'DONE'

export interface Page<T> {
  content: T[]
  page: number
  size: number
  totalElements: number
  totalPages: number
}

export interface User {
  id: string
  email: string
  role: Role
  enabled: boolean
  createdAt: string
}

export interface LoginResponse {
  accessToken: string
  tokenType: 'Bearer'
  expiresIn: number
  user: User
}

export interface Customer {
  userId: string
  firstName: string
  lastName: string
  email: string
  phone: string
  birthDate: string
  address: string
  status: CustomerStatus
  createdAt: string
  updatedAt: string
}

export interface Account {
  id: string
  accountNumber: string
  type: AccountType
  currency: Currency
  balance: number
  availableBalance: number
  status: AccountStatus
  openedAt: string
  overdraftLimit?: number
  interestRate?: number
  minimumBalance?: number
}

export interface RiskView {
  decision: RiskDecision
  reason: string
  probability: number
  uncertainty: number
  modelVersion: string
}

export interface Transaction {
  id: string
  reference?: string
  type: TxType
  status: TxStatus
  amount: number
  currency: Currency
  method: TxMethod
  description?: string
  accountId?: string
  sourceAccountId?: string
  destinationAccountNumber?: string
  createdAt: string
  updatedAt?: string
  /** ANALYST only */
  risk?: RiskView
}

export interface Review {
  id: string
  transactionId: string
  status: ReviewStatus
  createdAt: string
  assessment: RiskView
  verdict?: 'APPROVE' | 'BLOCK'
  comment?: string
  analystId?: string
  reviewedAt?: string
}

export interface AuditEvent {
  id: string
  eventType: string
  sourceService?: string
  entityType: string
  entityId: string
  actorId?: string
  actorRole: 'CLIENT' | 'ANALYST' | 'ADMIN' | 'SYSTEM'
  action?: string
  outcome?: 'SUCCESS' | 'FAILURE'
  correlationId: string
  payload?: Record<string, unknown>
  occurredAt: string
  recordedAt: string
}

/** Error format of the contract (section 6.1). */
export interface ApiErrorBody {
  timestamp?: string
  status: number
  error?: string
  code?: string
  message?: string
  path?: string
  correlationId?: string
  details?: Array<{ field: string; message: string }>
}

// ---- ml-service (read through the gateway: /api/v1/ml/**, staff only) ----

export interface ModelInfo {
  model_version: string
  registry_version: string | null
  model_source: 'mlflow' | 'local-bundle'
  model_uri: string
  alias: string | null
  loaded_at: string
  policy: Record<string, number | string | boolean>
  decision_semantics: Record<string, string>
}

export interface ModelReport {
  benchmark: Array<Record<string, number | string>>
  statistical_tests: Array<Record<string, number | string | boolean>>
  friedman: Record<string, { chi2: number; p_value: number; df: number }> & Record<string, unknown>
  statistical_summary: Record<string, unknown>
  calibration: Array<{ model: string; brier_raw: number; brier_calibrated: number }>
  conformal: Record<string, Record<string, number | string>>
  conformal_windows: Array<Record<string, number | string>>
  figures: string[]
}

export interface ProjectionPoint {
  oot_index: number
  true_label: 0 | 1
  raw_score: number
  fraud_probability: number
  human_review: boolean
  is_fp: boolean
  is_fn: boolean
  pca_x: number
  pca_y: number
  tsne_x: number
  tsne_y: number
  umap_x: number
  umap_y: number
}

export interface Projections {
  metadata: Record<string, unknown>
  quality_metrics: Record<string, Record<string, number | number[]>>
  points: ProjectionPoint[]
}

/** A held-out ULB row used by the simulator: only the amount is sent, ml-service replays the components. */
export interface DemoAmount {
  amount: number
  fraud: boolean
}
