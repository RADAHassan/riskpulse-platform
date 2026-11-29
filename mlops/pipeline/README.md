# MLflow pipeline

`run_pipeline.py` runs **Training → Evaluation → Statistical validation → Registry → Deployment**.
Each stage is a nested MLflow run under one parent run of the experiment `riskpulse-fraud`.

| Stage | Script | Output |
| :--- | :--- | :--- |
| Training | `train.py` | Parameters, bundle SHA-256, bundle artifact. `--mode train` retrains the 29-feature model (needs `ml/data/creditcard.csv`); `--mode import` logs the shipped bundle without retraining |
| Evaluation | `evaluate.py` | PR-AUC, ROC-AUC, F1, MCC, Brier raw/calibrated, latency, figures, benchmark table |
| Statistical validation | `validate_stats.py` | Friedman and Wilcoxon-Holm results, gates G1–G5 |
| Registry | `register.py` | pyfunc model registered as `riskpulse-fraud`; alias `champion` only if every gate passes, else `challenger` |
| Deployment | `deploy.py` | `POST /model/reload` on ml-serving, then checks the served registry version |

## Promotion gates

| Gate | Rule |
| :--- | :--- |
| G1 | No competitor is significantly better than XGBoost (Holm-adjusted p < 0.05 **and** higher mean PR-AUC) |
| G2 | Isotonic calibration lowers the Brier score versus raw scores |
| G3 | Conformal coverage on the served block: legit ≥ 0.99, fraud ≥ 0.80 |
| G4 | Single-transaction latency ≤ 1 ms |
| G5 | The omnibus Friedman test result is on record |

All figures come from `ml/artifacts/*` and from `ml/README.md` (copied verbatim into `reference_metrics.json`).
Nothing is recomputed in import mode.

## Run it

```powershell
# local MLflow server (SQLite), one terminal
$env:MLFLOW_DISABLE_AGENT_HINT = "1"
ml\.venv\Scripts\python -m mlflow server --host 127.0.0.1 --port 5055 `
  --backend-store-uri sqlite:///mlflow-local.db --artifacts-destination ./mlartifacts --serve-artifacts

# pipeline, another terminal
$env:MLFLOW_TRACKING_URI = "http://127.0.0.1:5055"
ml\.venv\Scripts\python mlops/pipeline/run_pipeline.py --mode import
ml\.venv\Scripts\python mlops/pipeline/run_pipeline.py --stages evaluate validate   # only some stages
```

Set `SERVING_URL` and `SERVICE_KEY` to enable the deployment stage. Exit code `2` means the gates failed:
the model is registered as `challenger` and is not deployed.

## Tests

`cd mlops/pipeline && pytest` — gate logic (including failure injection), a synthetic train run, and a full
import-mode run against a temporary SQLite MLflow.

## Windows notes

- `sqlalchemy<2.1` is pinned: a Windows Application Control policy can block the C extension of SQLAlchemy 2.1.
- `run_pipeline.py` forces UTF-8 output because MLflow prints emoji and cp1252 consoles crash on them.
- In containers set `PIPELINE_WORKDIR=/tmp` (read-only root filesystem).
