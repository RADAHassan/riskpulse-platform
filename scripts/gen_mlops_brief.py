"""Generate docs/reports/riskpulse_mlops_brief.pdf (short hand-over brief for the MLOps owner)."""

import subprocess
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
HTML = ROOT / "docs" / "reports" / "riskpulse_mlops_brief.html"
PDF = ROOT / "docs" / "reports" / "riskpulse_mlops_brief.pdf"

PAGE = """<!doctype html><html><head><meta charset="utf-8"><style>
@page { size: A4; margin: 14mm; }
body { font-family: 'Segoe UI', Arial, sans-serif; font-size: 12px; color:#0f172a; line-height:1.45 }
h1 { font-size: 22px; margin:0 0 2px } h2 { font-size: 15px; border-bottom:2px solid #1f5fbf; padding-bottom:2px; margin:16px 0 6px }
code, pre { font-family: Consolas, monospace; background:#f1f5f9; font-size: 11px } pre { padding:6px 8px; border-radius:4px; white-space:pre-wrap }
table { border-collapse:collapse; width:100% } th,td { border:1px solid #cbd5e1; padding:3px 6px; text-align:left; vertical-align:top } th { background:#eff6ff }
.ok { color:#0a7d4f; font-weight:600 } .todo { color:#a15c00; font-weight:600 } .muted { color:#64748b }
.flow { display:flex; gap:6px; margin:6px 0 } .flow div { flex:1; background:#dcfce7; border:1px solid #334155; border-radius:6px; padding:6px; text-align:center; font-weight:600 }
</style></head><body>
<h1>RiskPulse — MLOps hand-over brief</h1>
<p class="muted">Short guide for the MLOps owner: your role, what already exists, what remains, how to run it.</p>

<h2>1. Your role (Tasks 5 and 6 of the project)</h2>
<ul>
<li><b>Task 5 — MLflow:</b> track parameters, metrics, artifacts and model versions; automate
<i>Training &rarr; Evaluation &rarr; Statistical validation &rarr; Model registry &rarr; Deployment</i>.</li>
<li><b>Task 6 — FastAPI:</b> serve the model and return <code>prediction, probability, uncertainty, model_version</code>,
integrated with the Spring <code>risk-service</code>.</li>
<li>The ML research (benchmark, statistics, calibration, conformal) is already done in <code>ml/</code>. You package, track and serve it; you do not change its numbers.</li>
</ul>
<div class="flow"><div>train</div><div>evaluate</div><div>validate (gates)</div><div>register</div><div>deploy</div></div>

<h2>2. What is already done</h2>
<table><tr><th>Item</th><th>Where</th><th>Status</th></tr>
<tr><td>Fix of the model bundle (<code>torch</code> autoencoder + XGBoost config incompatibility)</td><td><code>ml/src/models/autoencoder.py</code>, <code>ml/src/ml/bundle_io.py</code></td><td class="ok">done, 10 tests</td></tr>
<tr><td>5-stage pipeline, one script per stage + orchestrator</td><td><code>mlops/pipeline/</code> (<code>run_pipeline.py</code>)</td><td class="ok">done, ran end to end against a real MLflow server</td></tr>
<tr><td>Promotion gates G1-G5 (Holm-adjusted Wilcoxon, Brier, conformal coverage, latency, Friedman on record)</td><td><code>mlops/pipeline/validate_stats.py</code></td><td class="ok">done, 8 tests</td></tr>
<tr><td>Registry <code>riskpulse-fraud</code>, alias <code>champion</code> only if all gates pass (else <code>challenger</code>)</td><td><code>register.py</code></td><td class="ok">done</td></tr>
<tr><td>Deployment: <code>POST /model/reload</code> then check the served registry version</td><td><code>deploy.py</code></td><td class="ok">verified: serving switched from v1 to v2</td></tr>
<tr><td>FastAPI service: <code>/predict</code>, <code>/predict/batch</code>, <code>/model/info|report</code>, <code>/projections</code>, health, <code>/metrics</code></td><td><code>mlops/serving/</code></td><td class="ok">done, 25 tests, 92 % coverage</td></tr>
<tr><td>Loads <code>models:/riskpulse-fraud@champion</code>, falls back to the local bundle if MLflow is down</td><td><code>serving/app/model_store.py</code></td><td class="ok">verified</td></tr>
<tr><td>Prometheus metrics (<code>riskpulse_ml_inference_seconds</code>, <code>..._uncertainty</code>, <code>..._predictions_total{decision}</code>, <code>..._human_review_total</code>, <code>..._model_info</code>)</td><td><code>serving/app/metrics.py</code></td><td class="ok">done</td></tr>
<tr><td>Dockerfiles (MLflow server, serving, pipeline job), non-root, base images pinned by digest</td><td><code>mlops/*/Dockerfile</code></td><td class="ok">written; serving image built</td></tr>
<tr><td>Integration in the decision flow (uncertain &rArr; human review, ML down &rArr; human review)</td><td><code>backend/risk-service</code></td><td class="ok">done, tested</td></tr></table>

<h2>3. What remains for MLOps</h2>
<table><tr><th>Task</th><th>Notes</th></tr>
<tr><td class="todo">Train mode with the real dataset</td><td><code>ml/data/creditcard.csv</code> is not in the repo (too large). Put the ULB file there and run <code>--mode train</code>. Never validated on real data, only on a synthetic CSV in the tests.</td></tr>
<tr><td class="todo">Run the stack and the pipeline job in Docker Compose / Kubernetes</td><td>Files are written (<code>infra/docker</code>, <code>infra/k8s/jobs</code>) but not yet executed end to end.</td></tr>
<tr><td class="todo">Rebuild <code>ml-serving</code> and <code>mlops-pipeline</code> images</td><td>Requirements were switched to <code>xgboost-cpu</code> (default wheel pulls ~1 GB of CUDA); images must be rebuilt.</td></tr>
<tr><td class="todo">Check the MLflow UI</td><td>Experiment <code>riskpulse-fraud</code>: nested runs per stage, gate tags, registered versions.</td></tr>
<tr><td class="todo">Optional improvements</td><td>Drift monitoring from <code>riskpulse_ml_*</code> metrics; scheduled pipeline run; challenger comparison before promotion.</td></tr></table>

<h2>4. How to run it (Windows, PowerShell)</h2>
<pre># ML environment (once)
cd ml; python -m venv .venv; .venv\\Scripts\\pip install -r requirements-dev.txt
cd ..

# tests
cd ml; ..\\ml\\.venv\\Scripts\\python -m pytest -q                 # predictor + bundle loader
cd ..\\mlops\\serving; ..\\..\\ml\\.venv\\Scripts\\python -m pytest # FastAPI (80 % gate)
cd ..\\pipeline; ..\\..\\ml\\.venv\\Scripts\\python -m pytest      # gates + pipeline

# pipeline against a local MLflow server
$env:MLFLOW_TRACKING_URI = "http://localhost:5000"
python mlops/pipeline/run_pipeline.py --mode import     # no dataset: logs the shipped results + bundle
python mlops/pipeline/run_pipeline.py --mode train      # with ml/data/creditcard.csv

# whole platform
scripts/dev-up.ps1     # then scripts/e2e.ps1</pre>
<p><b>Windows gotchas:</b> keep <code>sqlalchemy&lt;2.1</code> locally (a Windows Application Control policy blocks its C extension);
use <code>xgboost-cpu</code> in containers; run Vitest from PowerShell with an upper-case drive letter.</p>

<h2>5. Rules to respect</h2>
<ul>
<li>Do not change any ML figure: numbers come from <code>ml/artifacts/*</code> and <code>ml/README.md</code>.</li>
<li>No secret in Git; the serving refuses to start without <code>SERVICE_KEY</code>.</li>
<li>Decision invariant: an uncertain prediction is never auto-declined; ML failure &rArr; <code>HUMAN_REVIEW</code>, never <code>APPROVE</code>.</li>
<li>Commit with your own identity (Conventional Commits, scope <code>mlops</code>), branch <code>feat/...</code>, open a pull request.</li>
</ul>
</body></html>"""


def main() -> None:
    HTML.write_text(PAGE, encoding="utf-8")
    edge = next(p for p in (r"C:\Program Files (x86)\Microsoft\Edge\Application\msedge.exe",
                            r"C:\Program Files\Microsoft\Edge\Application\msedge.exe") if Path(p).exists())
    subprocess.run([edge, "--headless=new", "--disable-gpu", "--no-pdf-header-footer",
                    f"--print-to-pdf={PDF}", HTML.as_uri()], check=True, timeout=120)
    HTML.unlink()
    print(PDF)


if __name__ == "__main__":
    main()
