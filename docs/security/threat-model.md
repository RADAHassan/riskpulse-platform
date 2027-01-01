# Threat model (STRIDE)

Scope: the RiskPulse platform (React UI, API gateway, 6 Spring services, ml-serving, MLflow, PostgreSQL) deployed on Kubernetes.

## Trust zones and data flows

```mermaid
flowchart LR
  subgraph Z0["Zone 0 — Internet (untrusted)"]
    U["Browser / API client"]
  end
  subgraph Z1["Zone 1 — Edge (DMZ)"]
    ING["Ingress"]
    FE["Frontend (nginx)"]
    GW["API Gateway<br/>JWT, rate limit, headers"]
  end
  subgraph Z2["Zone 2 — Services (default-deny NetworkPolicies)"]
    AUTH["auth"]; CUS["customer"]; TX["transaction"]; RISK["risk"]; NOT["notification"]; AUD["audit"]
    ML["ml-serving"]
  end
  subgraph Z3["Zone 3 — Data and ML platform"]
    PG[("PostgreSQL<br/>1 DB + 1 role per service")]
    MLF["MLflow registry"]
  end
  subgraph Z4["Zone 4 — Supply chain"]
    GH["GitHub Actions"]; REG["GHCR (signed images)"]; KYV["Kyverno admission"]
  end
  U -->|HTTPS| ING --> FE --> GW
  GW -->|JWT| AUTH & CUS & TX & RISK & NOT & AUD
  GW -->|"read-only /api/v1/ml (staff), X-Service-Token"| ML
  TX -->|"JWT + service key"| RISK -->|"service key, timeout/CB"| ML
  RISK -->|"JWT + service key"| AUD & NOT
  AUTH & CUS & TX & RISK & NOT & AUD --> PG
  ML -->|champion alias| MLF --> PG
  GH -->|"build, scan, sign, SBOM, provenance"| REG -->|"signature verified"| KYV --> Z2
```

Trust boundaries: Z0→Z1 (TLS, JWT, rate limit), Z1→Z2 (JWT re-validation, service key, NetworkPolicy), Z2→Z3 (per-service DB role), Z4→Z2 (cosign verification by Kyverno).

## STRIDE analysis

| # | Threat | Category | Asset | Controls (where) |
| :-- | :-- | :-- | :-- | :-- |
| T1 | Stolen or forged access token | Spoofing | Identity | HS256 signature (secret ≥ 32 random chars, no default value) checked at the gateway and again in transaction and audit services; 30 min expiry; `TOKEN_EXPIRED` vs `UNAUTHENTICATED` |
| T2 | Credential stuffing / brute force on login | Spoofing | Accounts | BCrypt, login rate limit 5/min per client IP (real IP from `X-Forwarded-For`, trusted only from internal proxies), same `INVALID_CREDENTIALS` error for unknown user and wrong password, SIEM alert `AuthFailureSpike` + SOAR incident; registration limited per IP too (mass account creation) |
| T3 | Token replay after logout | Spoofing | Sessions | Short-lived access tokens (30 min), no refresh token (optional in the contract, not implemented), token kept in `sessionStorage` only |
| T4 | Forged internal call or forged identity headers | Spoofing / Elevation | Internal APIs | `/internal/**` needs `X-Service-Token`; the gateway never routes `/internal` (deny-all), discards any client `X-User-*` / `X-Service-Token` and sets them from the validated token; default-deny NetworkPolicies allow only the listed callers |
| T5 | Tampering with the audit trail | Tampering | Audit | PostgreSQL triggers forbid UPDATE / DELETE / TRUNCATE on the audit tables; write only through `/internal/audit/events` (service token); read only by ADMIN |
| T6 | Tampering with model or artifacts | Tampering | ML supply chain | Model only from the MLflow registry alias `champion`, promoted after statistical gates; bundle SHA-256 logged; signed images |
| T7 | Malicious / non-finite input sent to the model | Tampering | ml-serving | Strict Pydantic schemas (contract format and ULB format, finite numbers, bounds), size limits, service token required, `/predict` not routed by the gateway, errors never echo input |
| T8 | Tampered container image / dependency | Tampering | Supply chain | Digest-pinned bases, pinned action SHAs, SCA gates, Trivy image gate, cosign signature verified by Kyverno, SLSA provenance, SBOM |
| T9 | User denies a decision or a review | Repudiation | Decisions | Every model decision (`RISK_DECISION`, with probability, uncertainty, model version) and every analyst verdict (`REVIEW_VERDICT`, with analyst id and mandatory comment) is written to the audit trail; security incidents too (`SECURITY_INCIDENT`) |
| T10 | Access to another customer's data (BOLA/IDOR) | Information disclosure | Customer, account, transaction data | Ownership check in each service from the validated user id (`X-User-Id` / token `sub`), 404 for objects of others, `risk` details hidden from clients; verified by the e2e test with two clients |
| T11 | Leaking secrets in Git, logs or images | Information disclosure | Secrets | Gitleaks (pre-commit + CI), random secrets at deploy time, no default secret values, Sealed Secrets, errors without stack traces |
| T12 | Data exposure between services | Information disclosure | PostgreSQL | One database + one role per service, default-deny NetworkPolicies, no shared credentials |
| T13 | Request flood / expensive calls | Denial of service | Availability | Gateway rate limits (login per IP, default per user), body limits, batch limit on ml-serving, timeouts, HPA, PDB, resource limits, bounded DB pools; SIEM alert `RateLimitAbuse` |
| T14 | ml-serving outage turns into approvals | Denial of service / Elevation | Decision integrity | Timeout + retry + circuit breaker; fallback is `REVIEW` (`ML_UNAVAILABLE`), never `APPROVE`; alert `MlServingFallbackActive` |
| T15 | Automatic block of an uncertain prediction | Integrity (business) | Customers | risk-service rule: uncertainty ≥ 0.30 ⇒ REVIEW before any BLOCK; grey zone ⇒ REVIEW; tested in `RiskServiceTest` |
| T16 | Privilege escalation through a customer token | Elevation of privilege | Admin functions | Registration always creates CLIENT (role in the request ignored, tested); staff accounts only created by ADMIN; role gates at the gateway and in the services |
| T17 | Container breakout / privileged pod | Elevation of privilege | Cluster | Pod Security `restricted`, Kyverno policies (non-root, no privilege, read-only FS), no service-account token, least-privilege RBAC, optional Falco |
| T18 | Unsigned or foreign image deployed | Elevation of privilege | Cluster | Kyverno `verifyImages` (cosign keyless, Enforce in prod/CI), registry allow-list, no `:latest` |
| T19 | Vulnerable dependency discovered after release | Information disclosure / multiple | All | Dependabot, weekly scans, Trivy Operator + `NewCriticalVulnerability` alert |

## Residual risks (accepted, documented)

- Rate limiting is per gateway replica (no shared store): the effective limit scales with the replica count.
- The access token lives in `sessionStorage` (XSS would expose it); mitigated by a strict CSP and the 30-minute lifetime.
- Audit delivery is best effort (a failure is counted and alerted, not blocking).
- customer-service and risk-service trust the `X-User-*` headers set by the gateway: this relies on the NetworkPolicies (only the gateway reaches their public endpoints).
- The platform transactions are scored with replayed or neutral ULB components (model trained on the ULB dataset).
- Docker Desktop / kind are not a production-grade cluster: node hardening, etcd encryption and a real TLS ingress are out of scope.
