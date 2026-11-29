# Kubernetes validation (kind, 1 control-plane + 2 workers, overlay `dev`)

| Check | Result |
| :--- | :--- |
| Cluster, ingress-nginx, metrics-server | created by `scripts/k8s-up.ps1` |
| 9 workloads + PostgreSQL / MLflow StatefulSets running with probes, limits, hardened security contexts | yes (`kubectl -n riskpulse get pods`) |
| MLflow pipeline Job (import mode) | registered `riskpulse-fraud` v2, alias `champion`, ml-serving reloaded from the registry |
| `scripts/e2e.ps1` through a port-forward of the gateway | **39 passed**, 1 failed: the MLflow alias check, only because the port-forward uses `Host: localhost:15000` which MLflow's allowed-hosts list rejects (an artefact of the test, not of the platform) |

## Rolling update and rollback (real run, with traffic)

Zero-downtime strategy: `RollingUpdate`, `maxUnavailable: 0`, `maxSurge: 1`, readiness probes, `preStop` sleep.
During the whole operation a client posted one transaction every 300 ms through the gateway (JWT, full decision pipeline).

| Step | Command | Duration |
| :--- | :--- | :--- |
| Rolling update of `risk-service` to image `:v2` | `kubectl set image deploy/risk-service risk-service=...:v2` | 26 s |
| Rollback to the previous revision | `scripts/k8s-rollback.ps1 -Deployment risk-service` (`kubectl rollout undo`) | 26 s |
| Second update + second rollback | same commands | 26 s + 26 s |
| **Traffic during the 4 rollouts (≈ 2 min)** | | **309 requests accepted, 0 failed** |

## Defects found by running it (all fixed)

- `ingress-nginx` rejects the `server-snippet` annotation (snippets disabled by default): removed.
- MLflow was OOM-killed at 1 GiB inside the cluster: limit raised to 2 GiB, probe timeouts relaxed (5 s) because the three nodes share the host CPU during start-up.
- `k8s-up.ps1`: `kubectl patch -p` JSON quoting under PowerShell 5.1 (now `--patch-file`), stderr warnings treated as errors.
- `k8s-rollback.ps1` aborted on the kubectl warning about `last-applied-configuration` (now tolerated).
