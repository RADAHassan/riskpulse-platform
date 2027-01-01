# syntax=docker/dockerfile:1.7
FROM node:24-alpine@sha256:deb5d6677935319519001805859a80efb24b45a7e9e291f574809f3b938eba6f AS build
WORKDIR /app
COPY frontend/package.json frontend/package-lock.json ./
RUN --mount=type=cache,target=/root/.npm npm ci --no-audit --no-fund
COPY frontend/ ./
ARG VITE_API_BASE_URL=""
ARG VITE_GRAFANA_URL="http://localhost:3000"
ENV VITE_API_BASE_URL=$VITE_API_BASE_URL VITE_GRAFANA_URL=$VITE_GRAFANA_URL
RUN npm run build

# mainline: the stable branch did not yet ship the nginx fix of CVE-2026-113425
FROM nginxinc/nginx-unprivileged:mainline-alpine@sha256:b5047b9b76845eac124358373c6852377c52e4b05834a47647e955dd91cb8f1e
# security fixes of Alpine packages published after the base image was built (Trivy image gate)
USER 0
ARG SECURITY_REFRESH=local
# SECURITY_REFRESH changes on every CI run: the security-update layer is never reused from the build cache
RUN echo "security refresh: ${SECURITY_REFRESH}" && apk upgrade --no-cache
LABEL org.opencontainers.image.source="https://github.com/RADAHassan/riskpulse-platform" \
      org.opencontainers.image.title="riskpulse-frontend"
COPY --chown=101:101 frontend/nginx.conf /etc/nginx/conf.d/default.conf
COPY --from=build --chown=101:101 /app/dist /usr/share/nginx/html
USER 101
EXPOSE 8080
HEALTHCHECK --interval=15s --timeout=3s --start-period=10s --retries=3 \
  CMD ["wget", "-q", "-O", "/dev/null", "http://127.0.0.1:8080/healthz"]
