#!/usr/bin/env bash
# Creates the riskpulse-secrets Secret with random values (CI / throw-away clusters). Nothing is written to disk or logs.
set -euo pipefail
NS="${NS:-riskpulse}"
rnd() { openssl rand -base64 "${1:-24}" | tr -d '+/=\n'; }

mlflow_pw="$(rnd)"
args=(
  --from-literal=JWT_SECRET="$(rnd 48)"
  --from-literal=INTERNAL_SERVICE_TOKEN="$(rnd 32)"
  --from-literal=ADMIN_BOOTSTRAP_PASSWORD="$(rnd 15)a1"
  --from-literal=ANALYST_PASSWORD="$(rnd 15)a1"
  --from-literal=POSTGRES_PASSWORD="$(rnd)"
  --from-literal=POSTGRES_EXPORTER_PASSWORD="$(rnd)"
  --from-literal=POSTGRES_MLFLOW_PASSWORD="$mlflow_pw"
  --from-literal=MLFLOW_BACKEND_STORE_URI="postgresql+psycopg2://mlflow_user:${mlflow_pw}@postgres:5432/mlflow"
)
for db in AUTH CUSTOMER TRANSACTION RISK NOTIFICATION AUDIT; do args+=(--from-literal="POSTGRES_${db}_PASSWORD=$(rnd)"); done
kubectl get ns "$NS" >/dev/null 2>&1 || kubectl create namespace "$NS"
kubectl -n "$NS" delete secret riskpulse-secrets --ignore-not-found >/dev/null
kubectl -n "$NS" create secret generic riskpulse-secrets "${args[@]}" >/dev/null
echo "secret riskpulse-secrets created in namespace $NS"
