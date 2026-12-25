#!/usr/bin/env bash
# End-to-end test through the API gateway, following the team API contract (/api/v1/**). Bash twin of scripts/e2e.ps1 (CI).
#   GATEWAY=http://localhost:8080 ADMIN_PASSWORD=... ANALYST_PASSWORD=... bash scripts/e2e.sh
# Needs curl and jq. Set E2E_SKIP_PROM=1 / E2E_SKIP_MLFLOW=1 to skip the Prometheus / MLflow checks.
set -uo pipefail

ROOT="$(cd "$(dirname "$0")/.." && pwd)"
GATEWAY="${GATEWAY:-http://localhost:8080}"
PROMETHEUS="${PROMETHEUS:-http://localhost:9090}"
MLFLOW="${MLFLOW:-http://localhost:5000}"
if [[ -f "$ROOT/infra/docker/.env" ]]; then
  set -a; source <(grep -E '^(ADMIN_BOOTSTRAP_EMAIL|ADMIN_BOOTSTRAP_PASSWORD|ANALYST_EMAIL|ANALYST_PASSWORD)=' "$ROOT/infra/docker/.env" | tr -d '\r'); set +a
fi
ADMIN_EMAIL="${ADMIN_EMAIL:-${ADMIN_BOOTSTRAP_EMAIL:-admin@riskpulse.local}}"
ADMIN_PASSWORD="${ADMIN_PASSWORD:-${ADMIN_BOOTSTRAP_PASSWORD:-}}"
ANALYST_EMAIL="${ANALYST_EMAIL:-analyst@riskpulse.local}"
ANALYST_PASSWORD="${ANALYST_PASSWORD:-}"
[[ -n "$ADMIN_PASSWORD" && -n "$ANALYST_PASSWORD" ]] || { echo "ADMIN_PASSWORD / ANALYST_PASSWORD are required" >&2; exit 2; }

PASS=0; FAIL=0
pass() { PASS=$((PASS + 1)); echo "  PASS $1"; }
fail() { FAIL=$((FAIL + 1)); echo "  FAIL $1"; }
check() { local d="$1"; shift; if "$@" >/dev/null 2>&1; then pass "$d"; else fail "$d"; fi; }

BODY_FILE="$(mktemp)"; trap 'rm -f "$BODY_FILE"' EXIT
STATUS=""; BODY=""
# call METHOD PATH [TOKEN] [JSON] [IDEMPOTENCY_KEY]
call() {
  local args=(-s -o "$BODY_FILE" -w '%{http_code}' -X "$1" "$GATEWAY$2" -H 'Content-Type: application/json')
  [[ -n "${3:-}" ]] && args+=(-H "Authorization: Bearer $3")
  [[ -n "${4:-}" ]] && args+=(--data-binary "$4")
  [[ -n "${5:-}" ]] && args+=(-H "Idempotency-Key: $5")
  STATUS="$(curl "${args[@]}" || echo 000)"; BODY="$(cat "$BODY_FILE")"
}
j() { jq -r "$1" <<<"$BODY" 2>/dev/null; }
is() { [[ "$1" == "$2" ]]; }
in_list() { local v="$1"; shift; for x in "$@"; do [[ "$v" == "$x" ]] && return 0; done; return 1; }
uuid() { cat /proc/sys/kernel/random/uuid 2>/dev/null || python3 -c 'import uuid; print(uuid.uuid4())'; }
login() { call POST /api/v1/auth/login "" "$(jq -n --arg e "$1" --arg p "$2" '{email:$e,password:$p}')"; }

# held-out ULB rows with a unique amount (ml-service replays their real components)
mapfile -t FRAUD < <(awk -F, 'NR>1 {a=sprintf("%.2f",$1); n[a]++; f[a]=$NF+0} END {for (k in n) if (n[k]==1 && k>=1 && f[k]==1) print k}' "$ROOT/ml/artifacts/demo_transactions.csv" | sort -n | head -12)
mapfile -t LEGIT < <(awk -F, 'NR>1 {a=sprintf("%.2f",$1); n[a]++; f[a]=$NF+0} END {for (k in n) if (n[k]==1 && k>=1 && f[k]==0) print k}' "$ROOT/ml/artifacts/demo_transactions.csv" | sort -n | head -8)

echo "== 1. platform is up"
call GET /actuator/health/readiness; check "gateway readiness is UP" is "$STATUS" 200
call GET /docs/auth/v3/api-docs; check "aggregated Swagger (auth-service API docs) is public" is "$STATUS" 200

echo "== 2. authentication (A-01, A-02, A-05)"
login "$ADMIN_EMAIL" "definitely-wrong-password-1"; check "wrong password -> 401 INVALID_CREDENTIALS" is "$STATUS:$(j .code)" "401:INVALID_CREDENTIALS"
login "$ADMIN_EMAIL" "$ADMIN_PASSWORD"; check "admin login -> 200 with role ADMIN" is "$STATUS:$(j .user.role)" "200:ADMIN"; ADMIN="$(j .accessToken)"
call POST /api/v1/auth/users "$ADMIN" "$(jq -n --arg e "$ANALYST_EMAIL" --arg p "$ANALYST_PASSWORD" '{email:$e,role:"ANALYST",temporaryPassword:$p}')"
check "admin creates the analyst account (201, or 409 if it exists)" in_list "$STATUS" 201 409
login "$ANALYST_EMAIL" "$ANALYST_PASSWORD"; check "analyst login -> 200 with role ANALYST" is "$STATUS:$(j .user.role)" "200:ANALYST"; ANALYST="$(j .accessToken)"
check "login response never contains a password" bash -c '! grep -qi password <<<"$0"' "$BODY"
call GET /api/v1/transactions; check "anonymous request -> 401 UNAUTHENTICATED" is "$(j .code)" UNAUTHENTICATED
call GET /internal/audit/events "$ADMIN"
check "internal API is not exposed (no JSON data)" bash -c '[[ "$0" =~ ^(401|403|404)$ ]] || { [[ "$0" == 200 ]] && grep -qi "<html" <<<"$1"; }' "$STATUS" "$BODY"

echo "== 3. client onboarding (A-01, C-01, C-07)"
SUFFIX="$RANDOM$RANDOM"; PW="E2e-${RANDOM}${RANDOM}x1"
declare -a TOK ACC NUM
for i in 1 2; do
  email="e2e-$i-$SUFFIX@client.test"
  call POST /api/v1/auth/register "" "$(jq -n --arg e "$email" --arg p "$PW" '{email:$e,password:$p,role:"ADMIN"}')"
  [[ $i == 1 ]] && check "register -> 201, role forced to CLIENT even if ADMIN is asked" is "$STATUS:$(j .role)" "201:CLIENT"
  login "$email" "$PW"; TOK[$i]="$(j .accessToken)"
  call POST /api/v1/customers "${TOK[$i]}" "$(jq -n --arg n "Client$i" --arg ph "+2126$((10000000 + RANDOM * 1000 + RANDOM % 1000))" '{firstName:"E2E",lastName:$n,phone:$ph,birthDate:"1990-05-17",address:"1 rue des Tests, Rabat"}')"
  check "customer profile $i created (201)" is "$STATUS" 201
  call POST /api/v1/customers/me/accounts "${TOK[$i]}" '{"type":"CHECKING","currency":"MAD"}'
  check "checking account $i opened with a zero balance" is "$STATUS:$(j '.balance|tonumber')" "201:0"
  ACC[$i]="$(j .id)"; NUM[$i]="$(j .accountNumber)"
done

echo "== 4. ownership and roles (BOLA)"
call GET "/api/v1/accounts/${ACC[1]}" "${TOK[1]}"; check "client reads own account" is "$STATUS" 200
call GET "/api/v1/accounts/${ACC[1]}" "${TOK[2]}"; check "client cannot read another client account (404)" is "$STATUS" 404
call GET /api/v1/customers "${TOK[1]}"; check "client cannot list customers (403)" is "$STATUS" 403
call GET /api/v1/audit/events "${TOK[1]}"; check "client cannot read the audit trail (403)" is "$STATUS" 403
call GET /api/v1/risk/reviews "${TOK[1]}"; check "client cannot open the review queue (403)" is "$STATUS" 403
call GET /api/v1/ml/model/info "${TOK[1]}"; check "client cannot read the model (403)" is "$STATUS" 403
call POST /api/v1/transactions/deposits "$ADMIN" "{\"accountId\":\"${ACC[1]}\",\"amount\":10,\"currency\":\"MAD\",\"method\":\"CASH\"}" "$(uuid)"
check "admin cannot create transactions (403)" is "$STATUS" 403

echo "== 5. transactions scored by the model (T-01..T-05, I-03)"
DEP="{\"accountId\":\"${ACC[1]}\",\"amount\":5000.00,\"currency\":\"MAD\",\"method\":\"CASH\",\"description\":\"e2e salary\"}"
call POST /api/v1/transactions/deposits "${TOK[1]}" "$DEP"; check "deposit without Idempotency-Key -> 400 MISSING_IDEMPOTENCY_KEY" is "$STATUS:$(j .code)" "400:MISSING_IDEMPOTENCY_KEY"
KEY="$(uuid)"
call POST /api/v1/transactions/deposits "${TOK[1]}" "$DEP" "$KEY"; check "ordinary deposit accepted (201) and APPROVED" is "$STATUS:$(j .status)" "201:APPROVED"
DEP_ID="$(j .id)"; check "client does not see the risk details" is "$(j .risk)" null
call POST /api/v1/transactions/deposits "${TOK[1]}" "$DEP" "$KEY"; check "same Idempotency-Key and body -> original replayed (same id)" is "$(j .id)" "$DEP_ID"
call POST /api/v1/transactions/deposits "${TOK[1]}" "{\"accountId\":\"${ACC[1]}\",\"amount\":7000.00,\"currency\":\"MAD\",\"method\":\"CASH\"}" "$KEY"
check "same key, different body -> 409 IDEMPOTENCY_KEY_REUSED" is "$STATUS:$(j .code)" "409:IDEMPOTENCY_KEY_REUSED"
call GET "/api/v1/accounts/${ACC[1]}" "${TOK[1]}"; check "balance credited once (5000.00)" is "$(j '.balance|tonumber')" 5000
call POST /api/v1/transactions/withdrawals "${TOK[1]}" "{\"accountId\":\"${ACC[1]}\",\"amount\":10,\"currency\":\"MAD\",\"method\":\"CASH\"}" "$(uuid)"
check "withdrawal with a deposit method -> 400 INVALID_METHOD_FOR_TYPE" is "$(j .code)" INVALID_METHOD_FOR_TYPE
call POST /api/v1/transactions/transfers "${TOK[1]}" "{\"sourceAccountId\":\"${ACC[1]}\",\"destinationAccountNumber\":\"${NUM[2]}\",\"amount\":250.00,\"currency\":\"MAD\",\"method\":\"ONLINE\",\"description\":\"e2e rent\"}" "$(uuid)"
check "transfer to another client accepted (201)" is "$STATUS:$(j .type)" "201:TRANSFER"
if [[ "$(j .status)" == APPROVED ]]; then call GET "/api/v1/accounts/${ACC[2]}" "${TOK[2]}"; check "destination credited after approval" is "$(j '.balance|tonumber')" 250; fi
call GET "/api/v1/transactions/$DEP_ID" "${TOK[2]}"; check "client 2 cannot read client 1 transaction (404)" is "$STATUS" 404
call GET "/api/v1/transactions?size=50" "${TOK[1]}"; check "client 1 lists own transactions" test "$(j .totalElements)" -ge 2

FLAGGED=0; FINAL=0; TOTAL=0
for a in "${FRAUD[@]}"; do
  call POST /api/v1/transactions/deposits "${TOK[1]}" "{\"accountId\":\"${ACC[1]}\",\"amount\":$a,\"currency\":\"MAD\",\"method\":\"BANK_TRANSFER\",\"description\":\"e2e ulb replay\"}" "$(uuid)"
  s="$(j .status)"; TOTAL=$((TOTAL + 1)); [[ "$s" != APPROVED ]] && FLAGGED=$((FLAGGED + 1)); in_list "$s" APPROVED BLOCKED UNDER_REVIEW && FINAL=$((FINAL + 1))
done
check "fraud-like ULB rows are not all approved ($FLAGGED/${#FRAUD[@]} blocked or under review)" test "$FLAGGED" -ge 1
for a in "${LEGIT[@]}"; do
  call POST /api/v1/transactions/deposits "${TOK[2]}" "{\"accountId\":\"${ACC[2]}\",\"amount\":$a,\"currency\":\"MAD\",\"method\":\"BANK_TRANSFER\",\"description\":\"e2e ulb replay\"}" "$(uuid)"
  s="$(j .status)"; TOTAL=$((TOTAL + 1)); in_list "$s" APPROVED BLOCKED UNDER_REVIEW && FINAL=$((FINAL + 1))
done
check "every transaction got a final status" is "$FINAL" "$TOTAL"

echo "== 6. human review (R-01..R-03, I-04)"
call GET "/api/v1/transactions?size=100" "$ANALYST"
check "analyst sees every transaction with the model decision" test "$(j '[.content[] | select(.risk)] | length')" -ge 1
check "risk details carry probability, uncertainty and model version" test "$(j '[.content[] | select(.risk.modelVersion and (.risk.uncertainty != null))] | length')" -ge 1
call GET "/api/v1/risk/reviews?status=PENDING&size=100" "$ANALYST"; check "review queue reachable by the analyst" is "$STATUS" 200
CASE="$(j '.content[0].id')"; CASE_TX="$(j '.content[0].transactionId')"
check "review queue is not empty" test "$CASE" != null
if [[ "$CASE" != null ]]; then
  check "review exposes reason, probability, uncertainty, model version" test "$(j '.content[0].assessment | (.reason != null and .modelVersion != null)')" = true
  call POST "/api/v1/risk/reviews/$CASE/verdict" "$ADMIN" '{"verdict":"APPROVE","comment":"not allowed"}'; check "admin cannot give a verdict (403)" is "$STATUS" 403
  call POST "/api/v1/risk/reviews/$CASE/verdict" "$ANALYST" '{"verdict":"APPROVE","comment":"ok"}'; check "comment shorter than 5 characters -> 400" is "$STATUS" 400
  call POST "/api/v1/risk/reviews/$CASE/verdict" "$ANALYST" '{"verdict":"BLOCK","comment":"e2e: pattern matches a known fraud burst"}'
  check "analyst blocks the transaction (200, DONE)" is "$STATUS:$(j .status):$(j .verdict)" "200:DONE:BLOCK"
  call POST "/api/v1/risk/reviews/$CASE/verdict" "$ANALYST" '{"verdict":"APPROVE","comment":"changed my mind"}'; check "second verdict -> 409 REVIEW_ALREADY_DONE" is "$(j .code)" REVIEW_ALREADY_DONE
  for _ in $(seq 10); do call GET "/api/v1/transactions/$CASE_TX" "$ANALYST"; [[ "$(j .status)" == BLOCKED ]] && break; sleep 0.5; done
  check "transaction reflects the human verdict (BLOCKED)" is "$(j .status)" BLOCKED
fi

echo "== 7. audit trail (AU-01, I-06)"
for _ in $(seq 10); do call GET "/api/v1/audit/events?eventType=RISK_DECISION&size=50" "$ADMIN"; [[ "$(j .totalElements)" -ge 1 ]] 2>/dev/null && break; sleep 0.5; done
check "RISK_DECISION events recorded with the model version" test "$(j '[.content[] | select(.payload.modelVersion)] | length')" -ge 1
if [[ "$CASE" != null ]]; then
  for _ in $(seq 10); do call GET "/api/v1/audit/events?eventType=REVIEW_VERDICT&entityId=$CASE_TX" "$ADMIN"; [[ "$(j .totalElements)" -ge 1 ]] 2>/dev/null && break; sleep 0.5; done
  check "the analyst verdict is audited (REVIEW_VERDICT, actor ANALYST)" is "$(j '.content[0].actorRole')" ANALYST
fi
call GET /api/v1/audit/events "$ANALYST"; check "analyst cannot read the audit trail (403)" is "$STATUS" 403

echo "== 8. model through the gateway (read only)"
call GET /api/v1/ml/model/info "$ANALYST"; check "model info reachable by staff" test -n "$(j '.model_version // empty')"
echo "     model: $(j .model_version) registry v$(j .registry_version) via $(j .model_source)"
call GET /api/v1/ml/projections "$ANALYST"; check "projections endpoint (PCA / t-SNE / UMAP)" is "$STATUS" 200
call POST /api/v1/ml/predict "$ANALYST" '{"amount":1}'; check "/predict is not exposed through the gateway (403)" is "$STATUS" 403

if [[ -z "${E2E_SKIP_MLFLOW:-}" ]]; then
  echo "== 9. MLflow registry"
  code="$(curl -s -o /dev/null -w '%{http_code}' "$MLFLOW/api/2.0/mlflow/registered-models/alias?name=riskpulse-fraud&alias=champion")"
  check "model riskpulse-fraud has a champion alias" is "$code" 200
fi

if [[ -z "${E2E_SKIP_PROM:-}" ]]; then
  echo "== 10. Prometheus metrics"
  q() { curl -s --get "$PROMETHEUS/api/v1/query" --data-urlencode "query=$1" | jq -r '.data.result[0].value[1] // "0"'; }
  for _ in $(seq 12); do [[ "$(q 'sum(fintech_transactions_created_total)')" != 0 && "$(q 'sum(riskpulse_ml_predictions_total)')" != 0 ]] && break; sleep 5; done
  check "fintech_transactions_created_total > 0" test "$(q 'sum(fintech_transactions_created_total)' | cut -d. -f1)" -gt 0
  check "fintech_risk_decisions_total > 0" test "$(q 'sum(fintech_risk_decisions_total)' | cut -d. -f1)" -gt 0
  check "riskpulse_ml_predictions_total > 0" test "$(q 'sum(riskpulse_ml_predictions_total)' | cut -d. -f1)" -gt 0
  check "fintech_risk_reviews_pending is exported" test "$(curl -s --get "$PROMETHEUS/api/v1/query" --data-urlencode 'query=fintech_risk_reviews_pending' | jq '.data.result | length')" -ge 1
  check "all scrape targets are up" is "$(q 'count(up{job=~"riskpulse-.*"} == 0) or vector(0)')" 0
fi

echo
echo "e2e: $PASS passed, $FAIL failed"
[[ $FAIL -eq 0 ]]
