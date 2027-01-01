# Docker Compose validation (real run)

> This run used the first backend draft (commit fd92e97). The stack was then moved to the team backend; the same
> images were validated on Kubernetes ([`k8s-validation.md`](k8s-validation.md), run 2: e2e 48/48).

Stack: PostgreSQL, MLflow (PostgreSQL backend), ml-serving, MLflow pipeline job, 7 Spring services, frontend, Prometheus,
Alertmanager, Grafana, postgres-exporter, alert sink. Started with `scripts/dev-up.ps1`.

| Check | Result |
| :--- | :--- |
| `scripts/e2e.ps1` (login, BOLA, simulator, review, audit chain, model, Prometheus) | **44 passed, 0 failed** |
| MLflow pipeline job (import mode, PostgreSQL backend) | registered `riskpulse-fraud`, alias `champion`, ml-serving reloaded from the registry |
| Prometheus targets | 10 / 10 up |
| Alert rules loaded | 15 rules in 4 groups |
| Grafana dashboards provisioned | 10 / 10 |

## Real alert test (ml-serving stopped)

1. `docker stop riskpulse-ml-serving-1`
2. Simulator submits 10 transactions: **10 `HUMAN_REVIEW`, 0 `APPROVE`** (the fallback never approves).
3. `MlServingFallbackActive` (warning) fires within 10 s.
4. About 90 s later `ServiceDown` (**critical**) fires and is delivered by Alertmanager to the critical webhook receiver.

## Defects found by running the stack (all fixed)

- MLflow with SQLAlchemy 2.1 needs `postgresql+psycopg2://` (the default driver `psycopg` v3 is not installed).
- MLflow needs 1 GiB (OOM-killed at 512 MiB during the database migrations).
- The pipeline image lacked `ml/requirements.txt` (needed by the pyfunc log step).
- `dev-up.ps1` treated Docker progress output on stderr as an error under PowerShell 5.1.
- kube-linter: duplicated `AUDIT_SERVICE_URL` variable on the gateway, missing pod anti-affinity and PDB eviction policy.
