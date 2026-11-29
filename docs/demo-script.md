# Demo script (5 minutes maximum)

Prepare before recording: stack running (`scripts/k8s-up.ps1 -Monitoring -Security` or `scripts/dev-up.ps1`), simulator run once, browser tabs open
(UI, Grafana "System health", GitHub Security tab, a blocked pull request), terminal with `kubectl`.

| Time | Scene | What to say / show |
| :--- | :--- | :--- |
| 0:00–0:25 | **Problem and architecture** | Fraud scoring with microservices, FastAPI model, human review when the model is unsure. Show the architecture diagram (README). |
| 0:25–1:10 | **Decision flow in the UI** | Log in as admin. Transactions page: run the simulator (50 transactions). Dashboard KPIs: approve / human review / decline. Say: an uncertain prediction is never declined automatically. |
| 1:10–1:45 | **Human review queue** | Open the queue: probability, uncertainty, model version. Approve one, reject one. Audit page: the decisions with the model version, click "Verify hash chain". |
| 1:45–2:15 | **ML and MLOps** | Model page: benchmark, Friedman/Wilcoxon-Holm, calibration. Visualizations: UMAP coloured by errors then uncertainty. MLflow: pipeline runs, gates, alias `champion`. |
| 2:15–2:55 | **Kubernetes and monitoring** | `kubectl get pods,hpa`; Grafana "Load & scalability". Start the k6 run (already warmed up) and show replicas increasing; kill a pod: traffic continues. Mention the measured results in `docs/experiments/RESULTS.md`. |
| 2:55–3:10 | **Alert** | Stop ml-serving: transactions go to HUMAN_REVIEW (never approved), `ServiceDown` critical reaches the webhook. |
| **3:10–4:30** | **DevSecOps (80 s)** | **1)** A pull request blocked by a gate (fake secret or vulnerable dependency): show the red check. **2)** Security tab: CodeQL, Semgrep, Trivy results. **3)** Pipeline summary table (SAST, SCA, image scan, SBOM, cosign, ZAP). **4)** `kubectl apply` of an unsigned or root image: Kyverno refuses it with its message. **5)** Grafana "Security posture" dashboard (Trivy Operator). |
| 4:30–5:00 | **Conclusion** | What is verified (tests, e2e, chaos), limits, next steps. |

Rehearse once with a timer; keep the DevSecOps block between 60 and 90 seconds. The screenshot list is in `docs/screenshots/README.md`.
