# MLflow server

Image for the MLflow tracking server and model registry (`Dockerfile`, `requirements.txt`).

- **Backend store:** PostgreSQL (`MLFLOW_BACKEND_STORE_URI`, role `mlflow_user`, database `mlflow`).
- **Artifacts:** proxied by the server (`--serve-artifacts`) and stored on a volume at `/mlartifacts`, so clients do not need
  access to the storage.
- **Host check:** MLflow 3 validates the `Host` header. Set `MLFLOW_ALLOWED_HOSTS` to every name clients use
  (for example `mlflow:5000,localhost:5000`). Kubernetes probes send the pod address, so the probes set a `Host: mlflow:5000` header.
- **Security:** non-root (UID 10001), base image pinned by digest, credentials only from the environment.

```powershell
docker build -f mlops/mlflow/Dockerfile -t ghcr.io/radahassan/riskpulse-mlflow:dev .   # from the repo root
```

Registered model: `riskpulse-fraud` (alias `champion` = the version served by ml-serving, `challenger` = failed a promotion gate).

Status: validated on SQLite (local), on PostgreSQL in Docker Compose and in Kubernetes (StatefulSet, 2 GiB limit): the
pipeline Job registers `riskpulse-fraud` with alias `champion` and ml-serving loads it from the registry.
