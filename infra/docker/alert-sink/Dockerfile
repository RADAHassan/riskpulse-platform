# syntax=docker/dockerfile:1.7
FROM python:3.15-slim@sha256:0f67aa500f18586fe4e9bb124c4431661e28e5254fddab76027fc8b8fc751b8a
# pip is not needed at run time (its vendored copies are flagged by the image scan): it is removed
ARG SECURITY_REFRESH=local
# SECURITY_REFRESH changes on every CI run: the security-update layer is never reused from the build cache
RUN echo "security refresh: ${SECURITY_REFRESH}" && apt-get update && apt-get upgrade -y --no-install-recommends && rm -rf /var/lib/apt/lists/* \
 && python -m pip uninstall -y pip
RUN groupadd --gid 10001 app && useradd --uid 10001 --gid 10001 --no-create-home --shell /usr/sbin/nologin app
WORKDIR /app
COPY server.py .
USER 10001:10001
ENV PYTHONUNBUFFERED=1 PYTHONDONTWRITEBYTECODE=1
EXPOSE 9000
HEALTHCHECK --interval=15s --timeout=3s CMD ["python", "-c", "import urllib.request; urllib.request.urlopen('http://127.0.0.1:9000/alerts', timeout=2)"]
CMD ["python", "server.py", "9000"]
