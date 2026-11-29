#!/usr/bin/env bash
# Creates the riskpulse-secrets Secret with random values (CI / throw-away clusters). Nothing is written to disk or logs.
set -euo pipefail
NS="${NS:-riskpulse}"
rnd() { openssl rand -base64 "${1:-24}" | tr -d '+/=\n'; }

tmp="$(mktemp -d)"; trap 'rm -rf "$tmp"' EXIT
openssl genpkey -algorithm RSA -pkeyopt rsa_keygen_bits:3072 -out "$tmp/k.pem" 2>/dev/null   # PKCS#8
openssl pkey -in "$tmp/k.pem" -pubout -out "$tmp/p.pem"
mlflow_pw="$(rnd)"
args=(
  --from-literal=SERVICE_KEY="$(rnd 32)"
  --from-literal=JWT_PRIVATE_KEY="$(base64 -w0 "$tmp/k.pem")"
  --from-literal=JWT_PUBLIC_KEY="$(base64 -w0 "$tmp/p.pem")"
  --from-literal=SEED_ADMIN_PASSWORD="$(rnd 18)"
  --from-literal=SEED_ANALYST_PASSWORD="$(rnd 18)"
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
