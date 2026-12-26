# ml-serving (FastAPI)

Serves the fraud model with a calibrated probability, an uncertainty score and a platform decision.

## Model loading

1. If `MLFLOW_TRACKING_URI` is set, load `models:/riskpulse-fraud@champion` (the registry version is reported in every answer).
2. If MLflow is unreachable or has no champion, fall back to the local bundle (`model_source: local-bundle`).
3. `POST /model/reload` re-resolves the alias (called by the pipeline deployment stage).

## Endpoints

| Endpoint | Auth | Purpose |
| :--- | :--- | :--- |
| `POST /predict` | `X-Service-Token` (or `X-Service-Key`) | two formats: the team contract format sent by risk-service (banking fields → `prediction`, `probability`, `uncertainty`, `modelVersion`, `inferenceTimeMs`, `featureSource`) and the ULB format (`amount` + 28 features) |
| `POST /predict/batch` | same | ULB format, up to 256 rows |
| `GET /model/info`, `/model/report`, `/model/figures/{name}`, `/projections` | service token (the gateway exposes them read-only to staff under `/api/v1/ml/**`) | model metadata and the artifacts shown in the dashboard |
| `POST /model/reload` | service token | reload the champion (never routed by the gateway) |
| `GET /health/live`, `/health/ready`, `/metrics` | none | probes and Prometheus |

Schemas: `docs/contracts/endpoints.md` (contract format) and `docs/contracts/predict-*.schema.json` (ULB format).

## Feature bridge

The model scores `Amount + V1..V28` (ULB PCA components). For a platform transaction, `feature_bridge.py` replays the real
components when the amount matches exactly one held-out ULB row of `demo_transactions.csv` (`featureSource: ulb-replay`)
and otherwise uses neutral components (`featureSource: neutral`, V1..V28 = 0).

## Decision rule

`DECLINE` only when the calibrated probability is high, the conformal set is exactly `{FRAUD}` and the uncertainty is below 0.25.
Any other flagged prediction becomes `HUMAN_REVIEW`. An uncertain prediction is never auto-declined.

## Input hardening

- Exactly 28 finite features plus `amount`; unknown fields are rejected; `NaN`/`Infinity` give a 422 that does not echo the input.
- Batch size limit (`MAX_BATCH_SIZE`, default 256) and 1 MiB body limit.
- The service refuses to start without `SERVICE_KEY` (tests only: `ALLOW_INSECURE_DEV=true`).

## Prometheus metrics

`riskpulse_ml_inference_seconds`, `riskpulse_ml_prediction_uncertainty`, `riskpulse_ml_predictions_total{decision}`,
`riskpulse_ml_human_review_total`, `riskpulse_ml_model_info{version,source}`, plus HTTP request count and duration.

## Run locally

```powershell
cd mlops\serving
$env:SERVICE_KEY = "local-dev-key-change-me-0123456789"
$env:MLFLOW_TRACKING_URI = "http://127.0.0.1:5055"        # optional
$env:PYTHONPATH = "$PWD;$PWD\..\..\ml"
..\..\ml\.venv\Scripts\python -m uvicorn app.main:app --port 8000
..\..\ml\.venv\Scripts\python -m pytest                    # 33 tests, coverage gate 80 % (93 %)
```

## Container

```powershell
docker build -f mlops/serving/Dockerfile -t ghcr.io/radahassan/riskpulse-ml-serving:dev .   # from the repo root
```

Non-root (UID 10001), read-only root filesystem compatible (`/tmp` writable), base image pinned by digest.
Requirements use `xgboost-cpu`: the default `xgboost` wheel pulls about 1 GB of CUDA libraries on Linux.
