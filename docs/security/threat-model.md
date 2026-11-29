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
  GW -->|"JWT + X-Service-Key (analyst only)"| ML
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
| T1 | Stolen or forged access token | Spoofing | Identity | RS256 signature + issuer check at gateway **and** every service; 15 min expiry; JWKS key rotation (`JWT_PREVIOUS_PUBLIC_KEY`) |
| T2 | Credential stuffing / brute force on login | Spoofing | Accounts | Lockout after N failures (423), BCrypt, login rate limit 20/min per IP, uniform error for unknown user vs wrong password, audit events |
| T3 | Refresh-token theft and replay | Spoofing | Sessions | Rotation on each use; replay of a rotated token revokes the whole session (tested) |
| T4 | Forged internal call (bypassing the gateway) | Spoofing / Elevation | Internal APIs | `/internal/**` needs JWT **and** `X-Service-Key`; gateway strips client `X-Service-Key` and never routes `/internal`; NetworkPolicy allows only listed callers |
| T5 | Tampering with the audit trail | Tampering | Audit | DB trigger forbids UPDATE/DELETE/TRUNCATE; SHA-256 hash chain; `/verify` detects row edits and deletions (tested) |
| T6 | Tampering with model or artifacts | Tampering | ML supply chain | Model only from the MLflow registry alias `champion`, promoted after statistical gates; bundle SHA-256 logged; signed images |
| T7 | Malicious / non-finite features sent to the model | Tampering | ml-serving | Strict Pydantic schema (28 finite features), size limits, key required, errors never echo input |
| T8 | Tampered container image / dependency | Tampering | Supply chain | Digest-pinned bases, pinned action SHAs, SCA gates, Trivy image gate, cosign signature verified by Kyverno, SLSA provenance, SBOM |
| T9 | User denies a decision or a review | Repudiation | Decisions | Every decision, review resolution and login event is audited with actor, role, model version and probability |
| T10 | Access to another customer's data (BOLA/IDOR) | Information disclosure | Customer, transaction, notification data | Ownership check in each service from the JWT `customer_id` claim, role checks, tests per service |
| T11 | Leaking secrets in Git, logs or images | Information disclosure | Secrets | Gitleaks (pre-commit + CI), random secrets at deploy time, Sealed Secrets, log masking, RFC 7807 errors without stack traces |
| T12 | Data exposure between services | Information disclosure | PostgreSQL | One database + one role per service, default-deny NetworkPolicies, no shared credentials |
| T13 | Request flood / expensive calls | Denial of service | Availability | Gateway rate limits (IP, user, login), 1 MiB body limit, batch limit on ml-serving, HPA, PDB, resource limits |
| T14 | ml-serving outage turns into approvals | Denial of service / Elevation | Decision integrity | Timeout + retry + circuit breaker; fallback is `HUMAN_REVIEW`, never `APPROVE`; alert `MlServingFallbackActive` |
| T15 | Auto-decline of an uncertain prediction | Integrity (business) | Customers | `DecisionPolicy`: DECLINE only if confident (p, singleton conformal set, uncertainty < 0.25) |
| T16 | Privilege escalation through a customer token | Elevation of privilege | Admin functions | Role gates at the gateway and `@PreAuthorize` in services; simulator and user creation are ADMIN-only; tests for each role |
| T17 | Container breakout / privileged pod | Elevation of privilege | Cluster | Pod Security `restricted`, Kyverno policies (non-root, no privilege, read-only FS), no service-account token, least-privilege RBAC, optional Falco |
| T18 | Unsigned or foreign image deployed | Elevation of privilege | Cluster | Kyverno `verifyImages` (cosign keyless, Enforce in prod/CI), registry allow-list, no `:latest` |
| T19 | Vulnerable dependency discovered after release | Information disclosure / multiple | All | Dependabot, weekly scans, Trivy Operator + `NewCriticalVulnerability` alert |

## Residual risks (accepted, documented)

- Rate limiting is per gateway replica (no shared store): the effective limit scales with the replica count.
- The refresh token lives in `sessionStorage` (XSS would expose it); mitigated by a strict CSP and short access tokens.
- Audit delivery is best effort (a failure is counted and alerted, not blocking).
- A transaction whose risk call fails stays `PENDING_RISK` until reconciled manually.
- Docker Desktop / kind are not a production-grade cluster: node hardening, etcd encryption and a real TLS ingress are out of scope.
