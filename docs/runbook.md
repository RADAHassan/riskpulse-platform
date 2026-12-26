# Runbook

## Start, deploy, roll back

| Goal | Command |
| :--- | :--- |
| Local stack (Docker Compose) | `scripts/dev-up.ps1` (random secrets, builds, starts, runs the MLflow pipeline) then `scripts/e2e.ps1` |
| Stop (keep data / wipe data) | `scripts/dev-down.ps1` / `scripts/dev-down.ps1 -Purge` |
| Kubernetes (kind, dev overlay) | `scripts/k8s-up.ps1 -Monitoring -Security` (add `-InstallOperators` for Kyverno, Sealed Secrets, Trivy Operator on the first run) |
| New version | rebuild, `kind load docker-image`, `kubectl -n riskpulse set image deploy/<svc> <svc>=ghcr.io/radahassan/riskpulse-<svc>:<tag>`, `kubectl -n riskpulse rollout status deploy/<svc>` |
| Roll back one service / all | `scripts/k8s-rollback.ps1 -Deployment risk-service` / `scripts/k8s-rollback.ps1 -All` |
| Roll back to a given revision | `scripts/k8s-rollback.ps1 -Deployment risk-service -ToRevision 3` (history: `kubectl -n riskpulse rollout history deploy/risk-service`) |
| CI rollback | automatic `kubectl rollout undo` when integration tests fail (`delivery.yml`) |
| Re-run the MLflow pipeline | `kubectl -n riskpulse delete job mlops-pipeline --ignore-not-found; kubectl apply -k infra/k8s/jobs` |

URLs (kind): UI + API `http://riskpulse.localtest.me:8088`; Grafana / Prometheus / Alertmanager via `kubectl -n monitoring port-forward` (see `scripts/k8s-monitoring.ps1`).

## Reacting to alerts

Alert rules: `infra/monitoring/prometheus/rules/riskpulse-alerts.yml`. Severity `critical` pages, `warning` is handled in working hours.

### ServiceDown
`kubectl -n riskpulse get pods`, `kubectl -n riskpulse describe pod <pod>`, `kubectl -n riskpulse logs deploy/<svc> --previous`. If the last rollout is the cause: `scripts/k8s-rollback.ps1 -Deployment <svc>`. While ml-serving is down the platform keeps deciding: every transaction goes to `REVIEW` with reason `ML_UNAVAILABLE` (never approved).

### PodFailure
CrashLoopBackOff: read the previous logs (config/secret missing, DB unreachable, OOM). `ImagePullBackOff`: wrong tag, or Kyverno rejected an unsigned image (`kubectl get events -n riskpulse`). OOMKilled: raise the memory limit in `scripts/gen_k8s_base.py` and regenerate.

### HighCpuUsage / HighProcessCpu
Check the HPA (`kubectl -n riskpulse get hpa`). If already at maximum see **HpaAtMaximum**. Otherwise look at the "Microservices" dashboard for the hot endpoint.

### HpaAtMaximum
Raise `maxReplicas` (overlay) or the node capacity; check whether traffic is legitimate (rate limits, "Errors & alerts" dashboard).

### SlowResponses
"Microservices" dashboard: slowest endpoints. Usual suspects: ml-serving inference (dashboard "ML inference"), PostgreSQL connections (`hikaricp_connections_active`), circuit breaker open.

### HighErrorRate
"Errors & alerts" dashboard: which service and endpoint. Compare with the last deployment (`kubectl rollout history`); roll back when it started with the rollout.

### CircuitBreakerOpen / MlServingFallbackActive
risk-service cannot reach ml-serving. Check the ml-serving pods, the service key, the NetworkPolicy risk → ml-serving. Decisions made meanwhile are `REVIEW` (`ML_UNAVAILABLE`) cases: analysts clear them from the review queue.

### HighMlUncertainty
More than 10 % of predictions have an uncertainty of 0.25 or more (possible drift). Open "Uncertainty" and "Model performance" dashboards; compare the current model version; consider re-running the pipeline (`--mode train`) and promoting a new champion.

### ReviewQueueGrowing
Analysts are not keeping up: add reviewers, or check whether the model version changed (a new champion with a higher review rate).

### AuditTrailGap
risk-service could not deliver audit events (`fintech_risk_audit_failed_total`). Check audit-service and its database; the warning logs of risk-service list the missed events (transaction ids) so they can be replayed.

### NewCriticalVulnerability
Trivy Operator found a CRITICAL in a running image: `kubectl get vulnerabilityreports -n riskpulse -o wide`. Rebuild with the patched base image / dependency; the delivery pipeline gates (Trivy image) block new releases until it is fixed.

### Security alerts (SIEM / SOAR)
`AuthFailureSpike` (401), `AccessDeniedSpike` (403), `RateLimitAbuse` (429) come from the gateway request metrics;
`NewCriticalVulnerability` from Trivy Operator. The SOAR playbook of `alert-sink` writes each firing security alert as a
`SECURITY_INCIDENT` event in the audit trail: Audit page (admin) or `GET /api/v1/audit/events?eventType=SECURITY_INCIDENT`;
what the playbook did: `kubectl -n monitoring port-forward svc/alert-sink 9000` then `http://localhost:9000/incidents`.
Then: identify the source (gateway logs with the correlation id), lower the limits (`RATE_LIMIT_*` in `riskpulse-config`)
or block the client at the ingress, rotate the credentials of a targeted account, and close the incident in the team channel.

## Secret and key rotation

| Secret | Procedure |
| :--- | :--- |
| `JWT_SECRET` (HS256) | change it in the Secret, restart gateway, auth, transaction and audit services together; every session must sign in again |
| `INTERNAL_SERVICE_TOKEN` | change in the Secret (and `soar-audit-token` in `monitoring`), restart every service and ml-serving together (rolling restart: `kubectl -n riskpulse rollout restart deploy`) |
| Database passwords | `ALTER ROLE <db>_user PASSWORD '...'` in PostgreSQL, update the Secret, restart the owning service |
| Admin / analyst passwords | `PUT /api/v1/auth/me/password` (or an admin disables the account); `ADMIN_BOOTSTRAP_PASSWORD` is only used if the admin does not exist yet |
| Sealed Secrets | `scripts/seal-secret.ps1 -Output infra/k8s/overlays/prod/sealed-riskpulse-secrets.yaml`, commit, apply (re-seal after recreating the cluster) |

## Useful checks

```powershell
kubectl -n riskpulse get pods,hpa,pdb
kubectl -n riskpulse top pods
kubectl -n riskpulse get networkpolicy
kubectl get validatingpolicies,imagevalidatingpolicies
scripts/e2e.ps1 -Gateway http://riskpulse.localtest.me:8088 -SkipPrometheus -SkipMlflow
```
