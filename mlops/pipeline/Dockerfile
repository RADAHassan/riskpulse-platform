# syntax=docker/dockerfile:1.7
# One-shot job: Training -> Evaluation -> Statistical validation -> Registry -> Deployment.
# Build context: repository root.
FROM python:3.12-slim@sha256:df5f432ededef71dda688441d1e57f631b2427541ac6cce5cf65da41745d3f76 AS builder
ENV PIP_DISABLE_PIP_VERSION_CHECK=1
RUN python -m venv /opt/venv && /opt/venv/bin/pip install --no-cache-dir --upgrade pip setuptools
COPY mlops/pipeline/requirements.txt /tmp/requirements.txt
RUN --mount=type=cache,target=/root/.cache/pip /opt/venv/bin/pip install -r /tmp/requirements.txt \
 && /opt/venv/bin/python -m pip uninstall -y pip

FROM python:3.12-slim@sha256:df5f432ededef71dda688441d1e57f631b2427541ac6cce5cf65da41745d3f76
LABEL org.opencontainers.image.source="https://github.com/RADAHassan/riskpulse-platform" \
      org.opencontainers.image.title="riskpulse-mlops-pipeline"
# Debian security updates published after the base image was built (Trivy image gate)
# pip is not needed at run time (its vendored copies are flagged by the image scan): it is removed
ARG SECURITY_REFRESH=local
# SECURITY_REFRESH changes on every CI run: the security-update layer is never reused from the build cache
RUN echo "security refresh: ${SECURITY_REFRESH}" && apt-get update && apt-get upgrade -y --no-install-recommends && rm -rf /var/lib/apt/lists/* \
 && python -m pip uninstall -y pip
RUN groupadd --gid 10001 app && useradd --uid 10001 --gid 10001 --no-create-home --shell /usr/sbin/nologin app
ENV PATH=/opt/venv/bin:$PATH PYTHONDONTWRITEBYTECODE=1 PYTHONUNBUFFERED=1 HOME=/tmp \
    PIPELINE_WORKDIR=/tmp MLFLOW_DISABLE_AGENT_HINT=1 MPLCONFIGDIR=/tmp GIT_PYTHON_REFRESH=quiet
COPY --from=builder /opt/venv /opt/venv
WORKDIR /app
COPY ml/src ./ml/src
COPY ml/artifacts ./ml/artifacts
COPY ml/figures ./ml/figures
COPY ml/requirements.txt ./ml/requirements.txt
COPY mlops/pipeline/*.py mlops/pipeline/reference_metrics.json ./mlops/pipeline/
USER 10001:10001
# one-shot job: healthy while the pipeline environment (MLflow client, model stack) can be imported
HEALTHCHECK --interval=30s --timeout=20s --start-period=30s --retries=3 \
  CMD ["python", "-c", "import mlflow, xgboost"]
CMD ["python", "mlops/pipeline/run_pipeline.py", "--mode", "import"]
