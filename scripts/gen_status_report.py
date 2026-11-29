"""Generate docs/reports/riskpulse_project_status.pdf — full status report (done / verified / remaining, with explanations)."""

import subprocess
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
HTML = ROOT / "docs" / "reports" / "riskpulse_project_status.html"
PDF = ROOT / "docs" / "reports" / "riskpulse_project_status.pdf"

PHASES = [
    ("0", "Foundations (contracts, hooks, gitleaks)", 90, "Contracts and configs written. Pre-commit hooks never installed or run."),
    ("1", "ML fix + packaging", 100, "Verified: 10 pytest tests."),
    ("2", "MLOps / MLflow pipeline", 90, "Verified end to end on a local MLflow (SQLite). Not on PostgreSQL / Compose / K8s."),
    ("3", "FastAPI serving", 90, "Verified: 25 tests, 92 % coverage, run against MLflow champion. Docker image to rebuild."),
    ("4", "Spring Boot backend (8 modules)", 100, "Verified: mvn verify green, ~105 tests incl. Testcontainers + BOLA."),
    ("5", "React frontend", 95, "Verified: lint, 24 tests, build. Never opened against the live stack."),
    ("6", "Docker Compose stack + e2e", 55, "Files + scripts written, images built. Stack NEVER started, e2e NEVER run."),
    ("7", "Kubernetes (kind, kustomize, HPA)", 35, "Manifests generated + rendered (57 objects). No cluster created, no rollout/rollback done."),
    ("8", "Observability", 55, "promtool: rules + 6 unit tests OK. Dashboards generated. Nothing loaded in a live Prometheus/Grafana."),
    ("9", "Secure CI/CD pipeline", 5, "Only the pre-existing security.yml and a fixed ml-ci.yml. Almost everything remains."),
    ("10", "Cluster / runtime security", 45, "Kyverno policies tested offline (23 checks). NetworkPolicies/RBAC/operators written, not applied."),
    ("11", "Load tests + HA experiments", 0, "Not started."),
    ("12", "DevSecOps evidence (STRIDE, matrix, gate proofs)", 0, "Not started."),
    ("13", "Final report, runbook, demo script", 15, "Two short PDFs (backend architecture, MLOps brief) only."),
]

HTML_TXT = """<!doctype html><html><head><meta charset="utf-8"><style>
@page { size: A4; margin: 14mm 13mm; }
body { font-family: 'Segoe UI', Arial, sans-serif; font-size: 11.5px; color:#0f172a; line-height:1.45 }
h1 { font-size: 24px; margin:0 } h2 { font-size: 15.5px; border-bottom:2px solid #1f5fbf; padding-bottom:2px; margin:18px 0 6px }
h3 { font-size: 12.5px; margin:10px 0 3px; color:#1e3a8a }
code { font-family: Consolas, monospace; background:#f1f5f9; font-size: 10.5px; padding:0 2px }
table { border-collapse:collapse; width:100%; margin:4px 0 8px } th,td { border:1px solid #cbd5e1; padding:3px 6px; text-align:left; vertical-align:top } th { background:#eff6ff }
.muted { color:#64748b } .ok { color:#0a7d4f; font-weight:600 } .warn { color:#a15c00; font-weight:600 } .bad { color:#b3261e; font-weight:600 }
.bar { background:#e2e8f0; border-radius:4px; height:12px; width:110px; display:inline-block; vertical-align:middle } .bar i { display:block; height:12px; border-radius:4px; background:#1f5fbf }
.pb { page-break-before: always } .box { border:1px solid #cbd5e1; border-left:4px solid #1f5fbf; padding:6px 10px; background:#f8fafc; margin:6px 0 }
li { margin:1px 0 }
</style></head><body>
<h1>RiskPulse — Full project status report</h1>
<p class="muted">What was built, what was actually verified by running it, what remains, and why. Branch <code>feat/full-platform</code>.</p>

<h2>1. Executive summary</h2>
<div class="box"><b>Overall: about 50 % of the work is written, about 40 % has been verified by execution.</b><br>
The core (ML fix, MLflow pipeline, FastAPI serving, 8 Spring Boot modules, React UI) is complete and tested.
The infrastructure layers (Docker Compose, Kubernetes, monitoring, cluster security) are written but not yet run.
The secure CI/CD pipeline (your DevSecOps showcase), the load/HA experiments, the security evidence and the final report are still to do.</div>
<table><tr><th style="width:36px">#</th><th>Phase</th><th style="width:170px;white-space:nowrap">Progress</th><th>Verification status</th></tr>
__ROWS__</table>
<p><b>Totals verified by running:</b> ML 10 tests, serving 25 (92 % coverage), pipeline 8, backend ~105 (unit + WebMvc/WebTestClient + Testcontainers PostgreSQL), frontend 24, Kyverno 23 policy checks, promtool 15 rules + 6 rule unit tests. About <b>170 automated checks</b>.</p>

<h2>2. Architecture in one page</h2>
<p>Browser &rarr; <b>nginx</b> (React) &rarr; <b>API gateway</b> (JWT RS256 check, role gates, rate limits, security headers) &rarr; microservices
<code>auth</code>, <code>customer</code>, <code>transaction</code>, <code>risk</code>, <code>notification</code>, <code>audit</code> (one PostgreSQL database and one DB role per service).
<code>transaction-service</code> calls <code>risk-service</code>, which calls <b>ml-serving</b> (FastAPI, model <code>champion</code> loaded from <b>MLflow</b>) with timeout, retry and a circuit breaker.
The risk service applies the final decision and writes an audit event and a notification.</p>
<ul>
<li><b>Decision invariants:</b> (1) an uncertain prediction is never auto-declined (uncertainty &ge; 0.25 or conformal set &ne; {FRAUD} &rArr; human review); (2) any failure of ml-serving &rArr; <code>HUMAN_REVIEW</code>, never <code>APPROVE</code>.</li>
<li><b>Inter-service security:</b> propagated JWT <i>and</i> <code>X-Service-Key</code> on <code>/internal/**</code>; the gateway never exposes <code>/internal</code> and strips client-sent keys; ml-serving protected by the key.</li>
<li><b>Observability:</b> Micrometer / prometheus_client metrics with the required names (<code>riskpulse_ml_*</code>, <code>riskpulse_transactions_total</code>, <code>riskpulse_review_queue_size</code>).</li>
</ul>

<h2 class="pb">3. What was done, in detail</h2>
<h3>Phase 0 — Foundations</h3>
<ul>
<li><b>Tools installed</b> with winget: gh, kind, helm, k6, gitleaks, actionlint, hadolint, kubeconform, kube-linter, kyverno CLI. Maven downloaded manually (not on winget). <b>cosign is missing</b>.</li>
<li><code>docs/contracts/</code>: ports, image names, env vars, endpoints with roles, metric names, JSON schemas of <code>/predict</code>.</li>
<li><code>.pre-commit-config.yaml</code> (gitleaks, detect-private-key, hadolint, ruff, eslint; hooks pinned by SHA), <code>.gitleaks.toml</code>, <code>.hadolint.yaml</code>, <code>scripts/install-hooks.ps1</code>.</li>
</ul>
<h3>Phase 1 — ML fix</h3>
<ul>
<li>Restored <code>src/models/autoencoder.py</code> from git history (<code>5e53d47^</code>), made self-contained; added CPU <code>torch</code> to requirements; removed <code>continue-on-error</code> from <code>ml-ci.yml</code> and made it run pytest.</li>
<li><b>Second bug found (not in the brief):</b> XGBoost 3.4.1 cannot parse the <code>Config</code> section of the shipped bundle (<code>rng_state</code> stored in decimal) &rArr; "input stream corrupted". New <code>bundle_io.py</code> reloads using only the <code>Model</code> section (220 trees). Predictions unchanged. 10 tests.</li>
</ul>
<h3>Phase 2 — MLflow pipeline <span class="muted">(mlops/pipeline)</span></h3>
<ul>
<li>Five stages, one script each + <code>run_pipeline.py</code>; nested MLflow runs; two modes: <code>import</code> (dataset absent: logs shipped results + bundle) and <code>train</code> (retrains the canonical 29-feature model).</li>
<li>Promotion gates G1&ndash;G5: no competitor significantly better than XGBoost (Holm &alpha;=0.05); calibration improves Brier; conformal coverage &ge; 0.99 legit / 0.80 fraud; latency &le; 1 ms; Friedman test on record. Alias <code>champion</code> only if all pass, else <code>challenger</code>.</li>
<li>Run for real: registered <code>riskpulse-fraud</code> v1 then v2; the deploy stage reloaded ml-serving, which then reported <code>registry_version: 2</code> from source <code>mlflow</code>.</li>
<li>All numbers come from <code>ml/artifacts/*</code> and <code>ml/README.md</code> (copied into <code>reference_metrics.json</code>); none recomputed or invented.</li>
</ul>
<h3>Phase 3 — FastAPI serving <span class="muted">(mlops/serving)</span></h3>
<ul>
<li>Endpoints: <code>/predict</code>, <code>/predict/batch</code>, <code>/model/info|report|reload|figures</code>, <code>/projections</code>, <code>/health/live|ready</code>, <code>/metrics</code>.</li>
<li>Pydantic v2 strict schema (28 finite features), service key, batch/body limits. A bug found by tests: a <code>NaN</code> payload crashed the 422 response; fixed with a custom handler that never echoes input.</li>
<li>MLflow champion loading with automatic fallback to the local bundle. 25 tests, 92 % coverage (gate 80 %).</li>
</ul>
<h3>Phase 4 — Spring Boot backend <span class="muted">(Boot 4.2.0, Cloud 2026.0.0, Java 21)</span></h3>
<table><tr><th>Module</th><th>Highlights</th></tr>
<tr><td>common</td><td>Resource-server security (JWKS), <code>ServiceKeyFilter</code>, RFC 7807 handler (no stack trace), log masking, audit client, JWT-propagating REST client</td></tr>
<tr><td>auth-service</td><td>RS256 tokens (15 min), refresh-token rotation with reuse detection (replay revokes the whole session), lockout after N failures, BCrypt, JWKS with previous-key support for rotation, seed accounts from env vars</td></tr>
<tr><td>customer-service</td><td>CRUD; ownership checks (BOLA/IDOR): a CUSTOMER only reaches own record</td></tr>
<tr><td>transaction-service</td><td>Submit flow, admin simulator (replays demo payloads), status mapping, <code>riskpulse_transactions_total{decision}</code>; risk outage &rArr; <code>PENDING_RISK</code> + HUMAN_REVIEW</td></tr>
<tr><td>risk-service</td><td>Resilience4j (timeout, retry, circuit breaker), <code>DecisionPolicy</code>, review queue (<code>/api/reviews</code>, resolve), audit + notification, gauge <code>riskpulse_review_queue_size</code></td></tr>
<tr><td>notification-service</td><td>Notifications scoped per customer, mark-as-read with ownership check</td></tr>
<tr><td>audit-service</td><td>Append-only: DB trigger forbids UPDATE/DELETE/TRUNCATE + SHA-256 hash chain, advisory lock for concurrent writers, <code>/verify</code> endpoint (tamper detection tested)</td></tr>
<tr><td>api-gateway</td><td>JWT validation, role gates, rate limiting (IP / user / login), security headers, CORS allow-list, size limit, header stripping, RFC 7807 errors, static OpenAPI</td></tr></table>
<p><b>Real issues solved on the way:</b> Spring Cloud 2026.0 targets Boot 4.2 (not 4.1); Testcontainers 2 needs <code>name@digest</code> images; the CORS test needs an absolute base URL; <code>Decorators</code> lives in <code>resilience4j-all</code>.</p>
<h3>Phase 5 — React frontend</h3>
<ul><li>Pages: Login, Dashboard, Transactions (+ submit + simulator), Review queue (approve/reject), Customers, Audit (+ chain verification), Model (benchmark, stats, calibration, conformal), Visualizations (interactive PCA / t-SNE / UMAP by class, errors, uncertainty, review), Monitoring (Grafana links).</li>
<li>Gateway-only API access, 15-min access token in memory, single-flight refresh. nginx-unprivileged image with CSP, same-origin <code>/api</code> proxy. Windows gotcha: Vitest fails if the shell path has a lowercase drive letter.</li></ul>
<h3>Phases 6&ndash;8, 10 — Infrastructure (written)</h3>
<ul>
<li><b>Compose:</b> postgres (init script creates a role+DB per service), MLflow, ml-serving, pipeline job, 7 Spring services, frontend, Prometheus, Alertmanager, Grafana, postgres-exporter, alert sink; read-only FS, drop ALL caps, memory limits. <code>dev-up.ps1</code> generates random secrets and the RSA key pair; <code>e2e.sh</code>/<code>e2e.ps1</code> (login &rarr; simulator &rarr; decisions &rarr; review &rarr; audit &rarr; metrics).</li>
<li><b>Kubernetes</b> (generated by <code>gen_k8s_base.py</code>): namespace with PSA <i>restricted</i>, 9 hardened workloads, HPA (CPU 70 %), PDB, probes, topology spread, RollingUpdate maxUnavailable 0, PostgreSQL/MLflow StatefulSets, ingress, quota; overlays dev (1 replica, HPA 1&ndash;3) and prod (2 replicas, HPA 2&ndash;6); kind config (1 control-plane + 2 workers); <code>k8s-up.ps1</code>, <code>k8s-rollback.ps1</code>.</li>
<li><b>Monitoring:</b> 15 alert rules with the exact thresholds of the brief (CPU &gt; 80 %, p95 &gt; 2 s, errors &gt; 5 %, ML uncertainty, pod failure, service down = critical) <i>validated and unit-tested with promtool</i>; 10 dashboards (JSON); kube-prometheus-stack values, ServiceMonitors, PrometheusRule, Alertmanager routes.</li>
<li><b>Security:</b> default-deny NetworkPolicies + per-workload allow-lists, least-privilege RBAC, Kyverno policies (non-root, no privileged, no :latest, only ghcr.io/radahassan/*, requests/limits, probes, cosign keyless signature), <code>seal-secret.ps1</code>, Trivy Operator and Falco values. Kyverno 1.20 removed legacy ClusterPolicy, so policies are the CEL types (<code>ValidatingPolicy</code>, <code>ImageValidatingPolicy</code>); 23 offline checks pass.</li>
</ul>

<h2 class="pb">4. What is NOT verified (be honest about it)</h2>
<table><tr><th>Item</th><th>Risk / why it matters</th></tr>
<tr><td>Docker Compose stack never started; <code>e2e</code> never run</td><td class="warn">Most likely place for integration surprises (env names, healthchecks, MLflow allowed-hosts, read-only FS permissions).</td></tr>
<tr><td>Images <code>ml-serving</code> and <code>mlops-pipeline</code> built with the CUDA-pulling xgboost wheel</td><td>Requirements switched to <code>xgboost-cpu</code>; must be rebuilt (the old serving image is 2.5 GB).</td></tr>
<tr><td>kubeconform / kube-linter results never read</td><td>The command timed out (slow network); manifests only rendered with kustomize.</td></tr>
<tr><td>NetworkPolicies untested</td><td>A missing flow (e.g. kubelet, ingress, Prometheus, MLflow &rarr; PostgreSQL) would break the app silently.</td></tr>
<tr><td>MLflow on PostgreSQL, <code>--allowed-hosts</code> with Kubernetes probes</td><td>Only SQLite tested.</td></tr>
<tr><td>Pre-commit hooks, <code>.gitleaks.toml</code>, <code>ml-ci.yml</code> on GitHub</td><td>Never executed.</td></tr>
<tr><td>Train mode on the real dataset</td><td><code>ml/data/creditcard.csv</code> absent; demo transactions are <b>synthetic</b> (flagged), not ULB rows.</td></tr>
<tr><td>Grafana dashboards, Alertmanager routing</td><td>Generated JSON never loaded; PromQL checked syntactically only.</td></tr></table>

<h2>5. What remains, with explanation</h2>
<table><tr><th>#</th><th>Work item</th><th>What and why</th></tr>
<tr><td>A</td><td><b>Start Compose, fix, run e2e</b></td><td>Prove the whole flow for real (login, simulator, review, audit, Prometheus targets up). Then trigger a real alert (stop ml-serving &rArr; fallback + ServiceDown).</td></tr>
<tr><td>B</td><td><b>Kubernetes on kind</b></td><td>Create the cluster, ingress, metrics-server; deploy; show 2 replicas, HPA, health probes; do a <b>real rolling update then rollback</b> and record it in <code>docs/experiments/k8s-validation.md</code>.</td></tr>
<tr><td>C</td><td><b>Monitoring live</b></td><td>Install kube-prometheus-stack; confirm all targets UP, dashboards render, fire a real alert.</td></tr>
<tr><td>D</td><td><b>Cluster security live</b></td><td>Install Kyverno, Sealed Secrets, Trivy Operator; apply NetworkPolicies; show an unsigned/root/latest image refused with Kyverno's message.</td></tr>
<tr><td>E</td><td><b>Secure CI/CD (biggest item)</b></td><td>Pinned-by-SHA workflows: path-filtered builds + JaCoCo, CodeQL, Semgrep (SARIF), SonarCloud gate (skipped without token), Trivy fs/image/config, OWASP Dependency-Check, npm audit, pip-audit, Gitleaks, hadolint, Checkov, kubeconform, kube-linter, SBOM (CycloneDX), cosign keyless signing, SLSA provenance, push to GHCR, deploy to kind, OWASP ZAP baseline + API scan, e2e + k6 smoke, automatic <code>rollout undo</code>, harden-runner, Scorecard, release workflow, final summary table; extended Dependabot; <code>actionlint</code> must pass.</td></tr>
<tr><td>F</td><td><b>Load &amp; HA</b></td><td>k6 Normal &rarr; High &rarr; Overload &rarr; Recovery with thresholds; chaos (random pod kills, scale to 0, node drain); <code>run-experiment.ps1</code> measuring scaling time, recovery time, max replicas, throughput/latency/errors/CPU/RAM; results in <code>docs/experiments/RESULTS.md</code>.</td></tr>
<tr><td>G</td><td><b>DevSecOps evidence</b></td><td><code>threat-model.md</code> (STRIDE + Mermaid), <code>security-pipeline.md</code>, <code>controls-matrix.md</code> (OWASP Top 10, API Top 10, SLSA level), <code>gate-evidence.md</code> with throw-away PRs proving the gates block (fake secret, vulnerable dependency, root Dockerfile, no-limits manifest, unsigned image), updated <code>SECURITY.md</code>.</td></tr>
<tr><td>H</td><td><b>Report &amp; demo</b></td><td>Root <code>README.md</code> as the full report (badges, Mermaid diagrams, results taken from artifacts, real experiment numbers), <code>docs/runbook.md</code>, 5-min <code>docs/demo-script.md</code> (60&ndash;90 s DevSecOps), screenshot list, per-folder READMEs.</td></tr>
<tr><td>I</td><td><b>Open the pull request</b></td><td>Needs <code>gh auth login</code> (not authenticated on this PC) or use the GitHub web UI.</td></tr></table>

<h2 class="pb">6. Decisions, trade-offs and known limitations</h2>
<ul>
<li><b>RS256 + JWKS</b> instead of a shared secret: services never hold the signing key; rotation = publish previous public key.</li>
<li><b>Refresh token in sessionStorage</b> (access token in memory): survives reload, ends with the tab; XSS trade-off (an httpOnly cookie would need gateway changes).</li>
<li><b>Gateway rate limiting is in-memory per replica</b> (no Redis): effective limit &le; N &times; configured. Load tests need a higher limit via env.</li>
<li><b>Audit delivery is best-effort</b> (counter <code>riskpulse_audit_failures_total</code> + alert) so a business flow is not blocked.</li>
<li><b>Transaction &rarr; risk failure</b> leaves the transaction <code>PENDING_RISK</code> with HUMAN_REVIEW and no review case; there is no automatic reconciliation yet (future work).</li>
<li><b>The research predictor is stateful</b> (rolling score buffer, human cap): each ml-serving replica has its own state; access is serialised with a lock.</li>
<li><b>Jacoco gate</b> is 60 % lines per module (SonarCloud will enforce 70 % on new code once the token exists).</li>
<li><b>Maven built on the host</b>, jars copied into the images (Docker-internal Maven downloads failed on this unstable network).</li>
<li><b>Data inconsistency to flag:</b> <code>ml/README.md</code> quotes PCA trustworthiness 0.7064 / silhouette 0.7710, while <code>latent_projections.json</code> contains 0.6831 / 0.4841. The UI shows the artifact values; the final report should mention the discrepancy (the ML numbers were not altered).</li>
</ul>

<h2>7. Actions for you (Hassan)</h2>
<ul>
<li>Run <code>gh auth login</code>; install <code>cosign</code> (<code>winget install Sigstore.Cosign</code>); optionally <code>kubeseal</code>.</li>
<li>GitHub: add <code>SONAR_TOKEN</code> (SonarCloud project), enable GHCR package visibility (public), set branch protection on <code>main</code>, enable Code scanning / Dependabot alerts.</li>
<li>Add the ULB dataset to <code>ml/data/creditcard.csv</code> if you want real <i>train</i> mode and non-synthetic demo data (<code>python scripts/generate_demo_transactions.py</code>).</li>
<li>Take the screenshots and record the 5-minute demo once the stack runs.</li>
<li>Git: the local branch is pushed (commits authored as RADAHassan, no co-author trailer). The two brief PDFs and this report are <b>not committed yet</b>; <code>CLAUDE.md</code> was removed from the working tree by you &mdash; commit that deletion or rename.</li>
</ul>

<h2>8. How to resume</h2>
<table><tr><th>Goal</th><th>Command</th></tr>
<tr><td>All backend tests</td><td><code>cd backend; ./mvnw -B verify</code> (Docker running for Testcontainers)</td></tr>
<tr><td>Python tests</td><td><code>ml\\.venv\\Scripts\\python -m pytest</code> in <code>ml/</code>, <code>mlops/serving</code>, <code>mlops/pipeline</code></td></tr>
<tr><td>Frontend</td><td><code>cd frontend; npm ci; npm run lint; npm test; npm run build</code> (from PowerShell)</td></tr>
<tr><td>Alert rules</td><td><code>promtool test rules</code> via the pinned Prometheus image (see <code>infra/monitoring/prometheus/tests</code>)</td></tr>
<tr><td>Kyverno policy tests</td><td><code>docker run ghcr.io/kyverno/kyverno-cli:v1.20.0 test /k/tests</code> (the Windows exe is blocked by policy)</td></tr>
<tr><td>Whole platform</td><td><code>scripts/dev-up.ps1</code>, then <code>scripts/e2e.ps1</code>; Kubernetes: <code>scripts/k8s-up.ps1 -Monitoring -Security</code></td></tr></table>
</body></html>"""


def main() -> None:
    rows = ""
    for num, name, pct, note in PHASES:
        rows += (f'<tr><td>{num}</td><td>{name}</td><td style="white-space:nowrap"><span class="bar"><i style="width:{pct}%"></i></span> {pct} %</td>'
                 f"<td>{note}</td></tr>")
    HTML.write_text(HTML_TXT.replace("__ROWS__", rows), encoding="utf-8")
    edge = next(p for p in (r"C:\Program Files (x86)\Microsoft\Edge\Application\msedge.exe",
                            r"C:\Program Files\Microsoft\Edge\Application\msedge.exe") if Path(p).exists())
    subprocess.run([edge, "--headless=new", "--disable-gpu", "--no-pdf-header-footer",
                    f"--print-to-pdf={PDF}", HTML.as_uri()], check=True, timeout=120)
    HTML.unlink()
    print(PDF)


if __name__ == "__main__":
    main()
