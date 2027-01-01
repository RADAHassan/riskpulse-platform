# Services, ports, images, configuration

Images: `ghcr.io/radahassan/riskpulse-<service>:<short-sha>` (never `latest`, enforced by Kyverno).
All containers run as non-root (UID 10001), with a read-only root filesystem (`/tmp` is an `emptyDir`).

| Service | Container port | Image name | Database | Probes |
| :--- | :---: | :--- | :--- | :--- |
| `api-gateway` | 8080 | `riskpulse-api-gateway` | – | `/actuator/health/{liveness,readiness}` |
| `auth-service` (`Authentification-Service`) | 8081 | `riskpulse-auth-service` | `auth` | same |
| `customer-service` | 8082 | `riskpulse-customer-service` | `customer` | same |
| `transaction-service` | 8083 | `riskpulse-transaction-service` | `transaction` | same |
| `risk-service` | 8084 | `riskpulse-risk-service` | `risk` | same |
| `notification-service` (`notification_service`) | 8085 | `riskpulse-notification-service` | `notification` | same |
| `audit-service` | 8086 | `riskpulse-audit-service` | `audit` | same |
| `ml-serving` (FastAPI) | 8000 | `riskpulse-ml-serving` | – | `/health/live`, `/health/ready` |
| `frontend` (nginx-unprivileged) | 8080 | `riskpulse-frontend` | – | `/` |
| `mlflow` | 5000 | `riskpulse-mlflow` | `mlflow` | `/health` |
| `postgres` | 5432 | `postgres:17-alpine` (pinned by digest) | one DB per service | `pg_isready` |

Local host ports (Docker Compose): frontend `5173`, gateway `8080`, ml-serving `8000`, MLflow `5000`,
Prometheus `9090`, Grafana `3000`, Alertmanager `9093`, PostgreSQL `5432` (bound to `127.0.0.1`).

Spring services expose `/actuator/health/**` and `/actuator/prometheus` on the **service port**.
These paths are never routed by the gateway and are only reachable inside the cluster/compose network
(NetworkPolicy: only Prometheus and the kubelet probes).

## Environment variables

The backend follows the team API contract (`docs/architecture/api-documentation/Contrat d'API .pdf`).

### Common (all Spring services)

| Variable | Meaning |
| :--- | :--- |
| `DB_URL` | `jdbc:postgresql://postgres:5432/<db>` |
| `DB_USER` / `DB_PASSWORD` | Per-service DB role (least privilege, one role per database) |
| `INTERNAL_SERVICE_TOKEN` | Shared token, header `X-Service-Token`, for `/internal/**` (contract 7.3); also accepted by ml-serving |
| `JWT_SECRET` | HS256 secret (at least 32 random characters) — gateway, auth, transaction and audit services |
| `AUDIT_SERVICE_URL`, `NOTIFICATION_SERVICE_URL` | Downstream services |
| `JAVA_TOOL_OPTIONS` | `-XX:MaxRAMPercentage=75 -XX:+ExitOnOutOfMemoryError` |

No secret has a default value: a service without its secret refuses to start.

### auth-service (`backend/Authentification-Service`)

`JWT_EXPIRATION_SECONDS` (default 1800), `ADMIN_BOOTSTRAP_EMAIL` / `ADMIN_BOOTSTRAP_PASSWORD` (first ADMIN account,
created at start-up if missing), `CORS_ALLOWED_ORIGINS`. Analysts are created by an admin (`POST /api/v1/auth/users`).

### api-gateway

`CORS_ALLOWED_ORIGINS`, `RATE_LIMIT_LOGIN_PER_MINUTE` (contract default 5, per client IP), `RATE_LIMIT_DEFAULT_PER_MINUTE`
(default 100, per user), `<SERVICE>_URL` for each routed service, `ML_SERVICE_URL` (read-only `/api/v1/ml/**`).
The gateway validates the token, then sets `X-User-Id`, `X-User-Role`, `X-User-Email` and `X-Service-Token`;
values sent by the client for these headers are always discarded. Behind nginx / the ingress the client IP comes
from `X-Forwarded-For` (trusted only from private-range proxies).

### risk-service

`ML_SERVICE_URL`, `ML_TIMEOUT_MS` (default 500), `ML_MAX_RETRIES` (1), circuit breaker `ML_CB_*`,
`RISK_THRESHOLD_APPROVE` (0.20), `RISK_THRESHOLD_BLOCK` (0.85), `RISK_THRESHOLD_UNCERTAINTY` (0.30),
`TRANSACTION_SERVICE_URL`.

### transaction-service

`CUSTOMER_SERVICE_URL`, `RISK_SERVICE_URL`, timeouts `CUSTOMER_TIMEOUT_MS`, `RISK_TIMEOUT_MS`, `MOVEMENT_TIMEOUT_MS`.

### notification-service

`MAIL_HOST`, `MAIL_PORT`, `MAIL_USERNAME`, `MAIL_PASSWORD`, `MAIL_SMTP_AUTH`, `MAIL_STARTTLS`, `MAIL_FROM`.

### ml-serving

`SERVICE_KEY` (= `INTERNAL_SERVICE_TOKEN`), `MLFLOW_TRACKING_URI` (optional), `MODEL_URI` (default
`models:/riskpulse-fraud@champion`), `LOCAL_BUNDLE_PATH`, `LOCAL_CONFORMAL_PATH`, `MAX_BATCH_SIZE` (default 256), `ARTIFACTS_DIR`.

### frontend (build time)

`VITE_API_BASE_URL` (gateway), `VITE_GRAFANA_URL`.

## Databases

One PostgreSQL instance, databases `auth`, `customer`, `transaction`, `risk`, `notification`, `audit`, `mlflow`,
each owned by a dedicated role `<db>_user` (password from `POSTGRES_<DB>_PASSWORD`). Flyway owns the schema.
