# Endpoints

**Source of truth: the team API contract** — [`docs/architecture/api-documentation/Contrat d'API .pdf`](../architecture/api-documentation/).
Every public endpoint starts with `/api/v1` and goes through the gateway; every internal endpoint starts with `/internal`
and is never routed by the gateway. Swagger of each service through the gateway: `/swagger-ui.html` (menu per service).

| ID | Endpoint | Access |
| :--- | :--- | :--- |
| A-01 / A-02 | `POST /api/v1/auth/register` (role forced to CLIENT), `POST /api/v1/auth/login` (email + password → JWT HS256, 30 min) | public |
| A-03 / A-04 | `GET /api/v1/auth/me`, `PUT /api/v1/auth/me/password` | any signed-in user |
| A-05..A-08 | `POST/GET /api/v1/auth/users`, `GET/PATCH /api/v1/auth/users/{id}` | ADMIN |
| C-01..C-03 | `POST /api/v1/customers`, `GET/PUT /api/v1/customers/me` | CLIENT |
| C-04 / C-05 | `GET /api/v1/customers`, `GET /api/v1/customers/{userId}` | ADMIN, ANALYST |
| C-06 | `PATCH /api/v1/customers/{userId}/status` | ADMIN |
| C-07 / C-08 | `POST/GET /api/v1/customers/me/accounts` | CLIENT |
| C-09 / C-10 | `GET /api/v1/accounts/{id}` (owner or ANALYST), `PATCH /api/v1/accounts/{id}/status` | CLIENT owner, ANALYST, ADMIN |
| T-01..T-03 | `POST /api/v1/transactions/{transfers,withdrawals,deposits}` (header `Idempotency-Key` required) | CLIENT |
| T-04 / T-05 | `GET /api/v1/transactions/{id}`, `GET /api/v1/transactions` (filters, pagination; `risk` object for ANALYST only) | CLIENT (own), ANALYST |
| R-01..R-03 | `GET /api/v1/risk/reviews`, `GET /api/v1/risk/reviews/{id}`, `POST /api/v1/risk/reviews/{id}/verdict` | ANALYST |
| AU-01 | `GET /api/v1/audit/events` | ADMIN |
| platform | `GET /api/v1/ml/model/{info,report,figures/*}`, `GET /api/v1/ml/projections` (read only, never `/predict`) | ANALYST, ADMIN |

Internal (header `X-Service-Token`): I-01 `GET /internal/accounts/{id}`, I-02 `POST /internal/accounts/movements`,
I-03 `POST /internal/risk/assessments`, I-04 `PUT /internal/transactions/{id}/decision`, I-05 `POST /internal/notifications`,
I-06 `POST /internal/audit/events`; ml-serving `POST /predict` (risk-service only).

## Decision rule (risk-service, thresholds configurable)

| Condition | Decision | Reason |
| :--- | :--- | :--- |
| ml-service unavailable, timeout, open circuit or invalid answer | REVIEW | `ML_UNAVAILABLE` |
| uncertainty ≥ 0.30 | REVIEW | `HIGH_UNCERTAINTY` (never blocked automatically) |
| probability ≥ 0.85 | BLOCK | `HIGH_RISK` |
| probability < 0.20 | APPROVE | `LOW_RISK` |
| otherwise | REVIEW | `GRAY_ZONE` |

## ml-serving `/predict` formats

* Platform format (risk-service, contract 4.4): `{transactionId, type, method, amount, currency, hourOfDay, accountType,
  accountAgeDays, balanceBefore, customerAgeYears}` → `{prediction, probability, uncertainty, modelVersion, inferenceTimeMs,
  decision, reviewReason, featureSource, modelSource}`.
* ULB format (research, batch): [`predict-request.schema.json`](predict-request.schema.json) → [`predict-response.schema.json`](predict-response.schema.json).

The model scores `Amount + V1..V28` (anonymised PCA components of the ULB dataset). A platform transaction has no such
components: `featureSource=ulb-replay` when the amount matches exactly one held-out ULB row (the simulator and the load
tests use those amounts), `featureSource=neutral` otherwise (V1..V28 = 0, the mean of the centred components).
