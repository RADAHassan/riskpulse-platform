# RiskPulse — High-Availability MLOps FinTech Platform

[![Build & Test](https://github.com/RADAHassan/riskpulse-platform/actions/workflows/build-test.yml/badge.svg)](https://github.com/RADAHassan/riskpulse-platform/actions/workflows/build-test.yml)
[![Delivery](https://github.com/RADAHassan/riskpulse-platform/actions/workflows/delivery.yml/badge.svg)](https://github.com/RADAHassan/riskpulse-platform/actions/workflows/delivery.yml)
[![SAST](https://github.com/RADAHassan/riskpulse-platform/actions/workflows/sast.yml/badge.svg)](https://github.com/RADAHassan/riskpulse-platform/actions/workflows/sast.yml)
[![OpenSSF Scorecard](https://api.securityscorecards.dev/projects/github.com/RADAHassan/riskpulse-platform/badge)](https://securityscorecards.dev/viewer/?uri=github.com/RADAHassan/riskpulse-platform)

Fraud detection for banking operations (transfers, withdrawals, deposits): Spring Boot microservices, a statistically
validated ML model served with FastAPI and MLflow, a React console, Kubernetes with autoscaling, Prometheus / Grafana
supervision, and a DevSecOps delivery chain. **When the model is unsure, a human decides**: an uncertain prediction is
never blocked automatically, and if the model is unavailable every transaction goes to human review.

> Projet ML — JEE / LSI 2026 · Équipe de 5 · Script de démonstration (5 min) : [`docs/demo-script.md`](docs/demo-script.md)

## Contents

1. [Architecture](#architecture) · 2. [Microservices](#1-microservices-task-1) · 3. [Machine learning](#2-machine-learning-tasks-2-3-4-7) ·
4. [MLOps](#3-mlops-tasks-5-6) · 5. [Frontend](#4-frontend) · 6. [Kubernetes & HA](#5-kubernetes-and-high-availability-tasks-8-9) ·
7. [Monitoring](#6-monitoring-and-alerts-task-10) · 8. [DevSecOps](#7-devsecops-task-11) · 9. [Run it](#how-to-run) · 10. [Limits](#limits-and-next-steps)

## Architecture

```mermaid
flowchart LR
  U[Browser] -->|HTTPS| FE[frontend<br/>nginx]
  FE -->|/api/v1| GW[api-gateway<br/>JWT · RBAC · rate limit]
  GW --> AUTH[auth-service]
  GW --> CUS[customer-service]
  GW --> TX[transaction-service]
  GW --> RISK[risk-service]
  GW --> AUD[audit-service]
  GW -.read only.-> ML
  TX -->|I-01/I-02 accounts| CUS
  TX -->|I-03 assess| RISK
  RISK -->|/predict| ML[ml-serving<br/>FastAPI]
  RISK -->|I-04 verdict| TX
  RISK -->|I-06| AUD
  TX --> NOTIF[notification-service]
  ML --> MLF[(MLflow registry<br/>alias champion)]
  AUTH & CUS & TX & RISK & AUD & NOTIF --> PG[(PostgreSQL<br/>1 DB + 1 role per service)]
  PROM[Prometheus] -.scrape.-> GW & RISK & ML
  PROM --> AM[Alertmanager] --> SOAR[alert-sink<br/>SOAR playbook] -->|SECURITY_INCIDENT| AUD
  PROM --> GRAF[Grafana · 10 dashboards]
```

The business API follows the team contract ([`docs/architecture/api-documentation`](docs/architecture/api-documentation/)):
public endpoints `/api/v1/**` through the gateway, internal endpoints `/internal/**` never routed, header
`X-Service-Token` between services, errors in one JSON format with a stable business `code`.
Summary: [`docs/contracts/endpoints.md`](docs/contracts/endpoints.md).

## 1. Microservices (Task 1)

| Service | Port | Role |
| :--- | :---: | :--- |
| api-gateway | 8080 | single entry point: validates the JWT (HS256), role rules per route, rate limit (login 5/min per IP, 100/min per user), relays `X-User-*` and the service token (client values are discarded), correlation id |
| auth-service | 8081 | registration (role forced to CLIENT), login, admin creation of ANALYST / ADMIN accounts, BCrypt |
| customer-service | 8082 | customer profiles, CHECKING / SAVINGS accounts, atomic movements (I-02) |
| transaction-service | 8083 | transfers, withdrawals, deposits with `Idempotency-Key`, history, applies verdicts (I-04) |
| risk-service | 8084 | calls the model with retry, timeout (500 ms) and circuit breaker; decision rule; human review queue; audit |
| notification-service | 8085 | e-mail notifications and their journal |
| audit-service | 8086 | append-only audit journal (`/api/v1/audit/events`, ADMIN) |

Decision rule (thresholds configurable): ML unavailable → **REVIEW** (`ML_UNAVAILABLE`); uncertainty ≥ 0.30 → **REVIEW**
(`HIGH_UNCERTAINTY`, never blocked automatically); probability ≥ 0.85 → **BLOCK**; probability < 0.20 → **APPROVE**;
otherwise **REVIEW** (`GRAY_ZONE`). Ownership (BOLA): a client only reaches its own profile, accounts and transactions
(404 otherwise). Tests: `scripts/backend-test.ps1` runs all 7 modules (unit, WebMvc, Testcontainers) — all green.

## 2. Machine learning (Tasks 2, 3, 4, 7)

Numbers below come from `ml/artifacts/*` (details and methodology in [`ml/README.md`](ml/README.md) and the PDF reports in `docs/reports/`).

| Model (10 chronological OOT windows, 0.20 % review budget) | PR-AUC [95 % CI] | Recall | Calibrated Brier | Single-txn latency |
| :--- | :---: | :---: | :---: | :---: |
| Random Forest (5 seeds) | 0.7805 [0.6980, 0.8482] | 0.7493 | 0.000505 | 6.19 ms |
| **XGBoost (5 seeds, served)** | **0.7682 [0.6881, 0.8360]** | **0.7488** | **0.000526** | **0.141 ms** |
| MLP (5 seeds) | 0.7663 [0.6864, 0.8327] | 0.7417 | 0.000543 | 0.257 ms |
| Logistic Regression | 0.7613 [0.6657, 0.8351] | 0.7414 | 0.000544 | 0.405 ms |
| SVM (RBF, subsampled) | 0.2535 [0.1912, 0.3239] | 0.4056 | 0.001489 | 0.246 ms |

- **Statistical validation**: Friedman χ² = 21.28, p = 0.00028 (driven by SVM); without SVM χ² = 1.92, p = 0.589. Wilcoxon + Holm: XGBoost beats SVM (p_adj = 0.0078) and shows no detectable difference with RF, MLP, LR. XGBoost is kept for its 43.9× latency advantage over RF at equal calibrated quality.
- **Uncertainty (Task 4)**: Mondrian split-conformal on the served block: 99.56 % legit coverage, 81.82 % fraud coverage, 1.80 % conformal reviews; online uncertainty `2·min(p, 1−p)` drives the human-review routing.
- **Latent space (Task 7)**: PCA / t-SNE / UMAP of 2,900 OOT points (`ml/artifacts/latent_projections.json`): trustworthiness PCA 0.6831, t-SNE 0.9432, UMAP 0.9313. Note: `ml/README.md` quotes 0.7064 / 0.9479 / 0.9292 from an earlier run; the artifact values are the ones shown in the application.
- **Model ↔ platform bridge**: the model scores `Amount + V1..V28` (anonymised PCA components of the ULB dataset). Platform transactions do not carry those components: ml-serving replays the real components when the amount matches exactly one held-out ULB row (simulator, e2e and load tests use those amounts) and otherwise uses neutral components (0). Every answer says which (`featureSource`). See [`mlops/serving/app/feature_bridge.py`](mlops/serving/app/feature_bridge.py).

## 3. MLOps (Tasks 5, 6)

Reproducible pipeline (MLflow 3, PostgreSQL backend): **train → evaluate → statistical validation → register → deploy**,
with promotion gates G1–G5 (quality, calibration, no regression vs. reference, statistical test, smoke test) and the
alias `champion` on `riskpulse-fraud`. ml-serving (FastAPI) loads `models:/riskpulse-fraud@champion` (local bundle as
fallback), exposes `/predict`, `/model/info`, `/model/report`, `/projections`, `/metrics`. Runs as a one-shot job in
Compose and as a Kubernetes Job. Details: [`mlops/pipeline/README.md`](mlops/pipeline/README.md), [`mlops/serving/README.md`](mlops/serving/README.md).

## 4. Frontend

React 19 + TypeScript (Vite), served by unprivileged nginx with a strict CSP; same-origin `/api` proxy.
Menu by role: **client** (registration, profile, accounts, deposit / withdrawal / transfer, simulator, own transactions),
**analyst** (risk overview, all transactions with probability / uncertainty / model version, review queue with
APPROVE / BLOCK and a mandatory comment, customers, model, PCA / t-SNE / UMAP views, monitoring links),
**admin** (users, customers, audit trail, model). 25 tests (Vitest + Testing Library), ESLint, TypeScript strict.

## 5. Kubernetes and high availability (Tasks 8, 9)

kind cluster (1 control plane + 2 workers), kustomize `base` + overlays `dev` / `prod` / `ci`, generated by
[`scripts/gen_k8s_base.py`](scripts/gen_k8s_base.py): probes (startup, liveness, readiness), requests / limits,
`RollingUpdate` with `maxUnavailable: 0`, HPA CPU 70 % (2–6 in prod, 1–3 on the laptop), PodDisruptionBudget,
topology spread / anti-affinity, ingress-nginx, PostgreSQL and MLflow StatefulSets, MLflow pipeline Job.
Rolling update and rollback were demonstrated with traffic (0 failed requests): [`docs/experiments/k8s-validation.md`](docs/experiments/k8s-validation.md).
Load and chaos experiments (k6 phases, pod kill, scale to zero, node drain): [`docs/experiments/RESULTS.md`](docs/experiments/RESULTS.md).

## 6. Monitoring and alerts (Task 10)

kube-prometheus-stack (Prometheus, Alertmanager, Grafana), ServiceMonitors for the Spring services, ml-serving and PostgreSQL.
**18 alert rules** (unit-tested with `promtool`), with the thresholds of the statement: CPU > 80 %, response time > 2 s (p95),
errors > 5 %, high ML uncertainty, pod failure, service down (**critical**), plus circuit breaker, ML fallback,
review queue growth, audit gap, HPA at maximum and the SIEM rules below. **10 Grafana dashboards** as code:
system health, microservices, cluster, load & scalability, high availability, ML inference, model performance,
uncertainty, errors & alerts, security posture. Runbook per alert: [`docs/runbook.md`](docs/runbook.md).

## 7. DevSecOps (Task 11)

Security is checked automatically at every step, and a failing check **blocks** the change.

| Stage | Controls | Blocking |
| :--- | :--- | :--- |
| Commit | pre-commit: Gitleaks, ruff, eslint, hadolint | locally |
| Pull request | CodeQL (Java, TS, Python, Actions), Semgrep, SonarCloud · Gitleaks (full history) · Dependency review, OWASP Dependency-Check, npm audit, pip-audit · Trivy fs · actionlint | yes |
| Build | hadolint, Checkov (Dockerfiles, Kubernetes), kube-linter, kubeconform · Trivy image gate (CRITICAL, HIGH with fix) · SBOM CycloneDX (Syft) · **cosign keyless signature** · SLSA provenance | yes, nothing unsigned is pushed |
| Deploy (kind in CI) | Kyverno policies + e2e + k6 smoke + OWASP ZAP (baseline + API) · **automatic `rollout undo`** if integration tests fail | yes |
| Cluster | Pod Security `restricted`, RBAC, default-deny NetworkPolicies (only the real service-to-service calls), Kyverno Enforce (non-root, no `:latest`, limits, probes, allowed registries, signed images), Sealed Secrets, Trivy Operator (continuous scans), Falco (optional) | admission refused |
| Run: **SIEM** | security signals centralised in Prometheus / Grafana: gateway 401 / 403 / 429 rates, Kyverno denials, Trivy findings; rules `AuthFailureSpike`, `AccessDeniedSpike`, `RateLimitAbuse`, `NewCriticalVulnerability` | alerts |
| Run: **SOAR** | automatic responses: Alertmanager routing, playbook *record-security-incident* (every firing security alert is written as `SECURITY_INCIDENT` in the append-only audit trail), CI auto-rollback, Kyverno refusal | automatic |

Supply chain: every third-party GitHub Action pinned by commit SHA, base images pinned by digest, Dependabot,
OpenSSF Scorecard. Application: no secret has a default value (services refuse to start), secrets generated at random
per environment, BCrypt, role checks at the gateway and in the services, idempotency keys, correlation ids.
Evidence: [`docs/security/gate-evidence.md`](docs/security/gate-evidence.md) · threat model (STRIDE)
[`docs/security/threat-model.md`](docs/security/threat-model.md) · pipeline [`docs/security/security-pipeline.md`](docs/security/security-pipeline.md) ·
controls matrix [`docs/security/controls-matrix.md`](docs/security/controls-matrix.md) · policy [`SECURITY.md`](SECURITY.md).

## How to run

| Goal | Command (PowerShell, Windows) |
| :--- | :--- |
| Backend tests (all modules) | `scripts/backend-test.ps1` |
| Local stack (Docker Compose) | `scripts/dev-up.ps1` then `scripts/e2e.ps1` — UI http://localhost:5173 |
| Kubernetes (kind) | `scripts/k8s-up.ps1 -Monitoring -Security -InstallOperators` — UI http://riskpulse.localtest.me:8088 |
| Load / chaos experiment | `scripts/run-experiment.ps1 -Scenario load` (or `kill`, `scale0`, `drain`) |
| Roll back | `scripts/k8s-rollback.ps1 -Deployment risk-service` |

Accounts: the ADMIN account is created at start-up (`ADMIN_BOOTSTRAP_EMAIL` / `ADMIN_BOOTSTRAP_PASSWORD`, random,
in `infra/docker/.env` or the Kubernetes secret); the ANALYST account is created by the admin (done by `dev-up.ps1` and
the e2e test); clients register themselves in the UI. Operations: [`docs/runbook.md`](docs/runbook.md).

## Repository layout

| Path | Content |
| :--- | :--- |
| [`backend/`](backend/) | 7 Spring Boot services (Maven multi-module), `Dockerfile.platform` |
| [`frontend/`](frontend/) | React console |
| [`ml/`](ml/) | research, benchmark, statistical validation, uncertainty, artifacts |
| [`mlops/`](mlops/) | MLflow pipeline, MLflow server image, FastAPI serving |
| [`infra/`](infra/) | Docker Compose, Kubernetes, monitoring, security policies, load tests |
| [`.github/`](.github/) | CI/CD workflows |
| [`docs/`](docs/) | contracts, security, experiments, runbook, demo script, reports |

## Limits and next steps

- The model is trained on the anonymised ULB dataset; platform transactions are scored with replayed or neutral components (see the bridge above). A model trained on the platform's own banking features is the main next step.
- SIEM / SOAR are a lightweight implementation with the existing tools; a dedicated product (Wazuh, Elastic Security, Splunk SOAR) and log centralisation (Loki) are natural extensions.
- Laptop cluster: HPA limited to 3 replicas per service; experiments measure behaviour, not production capacity.
- Notification e-mails need a real SMTP server (`MAIL_HOST`); without it they are journaled as failed.
- Access tokens last 30 minutes; refresh tokens (optional in the contract) are not implemented.

## Team

| Role | Title | Tasks |
| :--- | :--- | :---: |
| Backend | Back-end Engineer — Spring Boot microservices | 1 |
| Frontend | Front-end Developer — React console | 7 (UI) |
| Machine learning | Data Scientist — modelling and statistical validation | 2, 3, 4, 7 |
| MLOps | MLOps Engineer — model lifecycle (MLflow) | 5, 6 |
| DevSecOps / Platform | **DevSecOps & Cloud-Native Platform Engineer — integration and delivery** (DevSecOps, Platform Engineering / Kubernetes, SRE / observability, SecOps with SIEM / SOAR, integration and release management) | 8, 9, 10, 11 |

Details (French): [`docs/equipe-et-roles.md`](docs/equipe-et-roles.md). Contribution rules: [CONTRIBUTING.md](CONTRIBUTING.md).
