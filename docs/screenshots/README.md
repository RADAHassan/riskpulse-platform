# Screenshots to take

Save them in this folder with the names below, and reference them from the root README.

| File | What to capture |
| :--- | :--- |
| `01-login.png` | Login page |
| `02-dashboard.png` | Dashboard KPIs after running the simulator |
| `03-transactions.png` | Transactions list with statuses and uncertainty bars |
| `04-review-queue.png` | Human review queue (probability, uncertainty, model version) |
| `05-audit-verify.png` | Audit trail and the "chain intact" message |
| `06-model.png` | Model page: benchmark and statistical tests |
| `07-visualizations-umap.png` | UMAP coloured by errors, and one coloured by uncertainty |
| `08-mlflow-runs.png` | MLflow experiment: nested runs of the pipeline |
| `09-mlflow-registry.png` | Registered model `riskpulse-fraud` with alias `champion` |
| `10-grafana-system-health.png` | Grafana "System health" |
| `11-grafana-load-hpa.png` | Grafana "Load & scalability" during the k6 run (replicas rising) |
| `12-grafana-uncertainty.png` | Grafana "Uncertainty & human review" |
| `13-grafana-security-posture.png` | Grafana "Security posture" |
| `14-alertmanager-critical.png` | Alertmanager with `ServiceDown` firing |
| `15-kubectl-pods-hpa.png` | `kubectl -n riskpulse get pods,hpa` |
| `16-rollout-rollback.png` | `rollout status` then `rollout undo` |
| `17-actions-pipeline-summary.png` | GitHub Actions run with the control summary table |
| `18-security-tab.png` | GitHub Security tab (CodeQL, Semgrep, Trivy alerts) |
| `19-blocked-pr.png` | A pull request blocked by a failing gate |
| `20-kyverno-denied.png` | Terminal: unsigned image rejected by Kyverno |
| `21-sonarcloud-gate.png` | SonarCloud quality gate (when the token is configured) |
