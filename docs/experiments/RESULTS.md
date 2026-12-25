# Load and high-availability results (real runs)

Environment: laptop, Docker Desktop, kind (1 control plane + 2 workers sharing the same host CPU), overlay `dev`
(1 replica per service at rest, HPA CPU 70 %, 1 → 3 replicas). Security layer active (NetworkPolicies, Kyverno).
Traffic: k6 through the ingress (`scripts/run-experiment.ps1`), real deposits of held-out ULB amounts by 40 throw-away
clients, so every request goes gateway → transaction → customer → risk → ml-serving → audit. The gateway rate limits are
raised during the run (load-test mode) and restored afterwards. Raw data: `infra/load-tests/results/<scenario>/`
(`k6.csv`, `samples.csv` every 5 s, `phases.csv`, `summary.json`).

## Scenario `load`: Normal → High → Overload → Recovery

| Phase | VUs | Duration | Requests | Throughput | p50 | p95 | p99 | Errors | Max replicas (> 1) |
| :--- | :---: | :---: | :---: | :---: | :---: | :---: | :---: | :---: | :--- |
| Normal | 5 | 92 s | 724 | 7.9 req/s | 471 ms | 1,844 ms | 2,442 ms | 0 % | auth 2, ml-serving 2 |
| High | 25 | 121 s | 1,248 | 10.3 req/s | 1,706 ms | 5,836 ms | 21,022 ms | 0 % | gateway 2, auth 2, ml-serving 2 |
| Overload | 70 | 120 s | 2,813 | 23.4 req/s | 2,655 ms | 6,263 ms | 8,732 ms | 1.24 % | gateway 2, auth 2, customer 2, ml-serving 2 |
| Recovery | 5 | 149 s | 2,148 | 14.4 req/s | 212 ms | 1,130 ms | 2,386 ms | 0 % | gateway 3, audit 2, auth 2, customer 2, frontend 2, ml-serving 2 |

Total: 7,093 requests, 6,898 transactions decided, **0.49 % failed requests** over the whole run (all in the overload phase).

| Measure | Value |
| :--- | :--- |
| Scaling time (first new replica after the start of the high phase) | api-gateway **55 s**, customer-service 144 s, audit-service and frontend 293 s |
| Recovery time (after the end of the overload phase, first 10 s window with p95 < 2 s and errors < 5 %) | **10 s** |
| Errors during normal, high and recovery phases | 0 % |

### Interpretation

- **Availability holds**: no failed request outside the overload phase, 1.24 % under a load of 70 concurrent users, and the
  platform is back below the 2 s threshold 10 s after the overload ends.
- **The HPA reacts**: the gateway gets a second replica within a minute of the load increase, then customer, audit and
  frontend follow; replicas stay up during recovery (scale-down stabilisation), which is why the recovery phase is fast.
- **Latency is bounded by the laptop**, not by the design: the three kind nodes share one CPU, and the decision path is
  synchronous (transaction → customer → risk → ml-serving → audit). p95 is above 2 s in the high and overload phases,
  which is exactly what the `SlowResponses` alert is for. The HPA maximum is 3 on the laptop (6 in the `prod` overlay).
- risk-service and transaction-service did not reach the 70 % CPU target: their time is spent waiting on the downstream
  calls, so CPU-based autoscaling is the wrong signal for them; a latency or queue-based metric (KEDA) is a next step.

## Scenario `kill`: steady load (12 clients) + an application pod killed every 8 s

Laptop profile: **one replica per service**. Raw data: `infra/load-tests/results/kill-1replica/` (`events.log` lists the
killed pods).

| Time (UTC) | Pod killed | Effect on clients |
| :--- | :--- | :--- |
| 16:24:51 – 16:25:08 | notification-service, audit-service ×2 | **none**: these services are off the synchronous decision path (calls are asynchronous / best effort) |
| 16:25:17 | frontend (only replica; the ingress sends `/api` through it) | requests fail |
| 16:25:26 | customer-service (only replica; transaction-service checks accounts through it) | requests fail with `503 SERVICE_UNAVAILABLE` (contract code) |
| 16:26:04 | replacements ready | traffic back to normal **without any manual action** |

| Measure | Value |
| :--- | :--- |
| Requests | 11,841 in 144 s (1,931 accepted before the outage, 384 after) |
| Outage window | **40 s** (16:25:23 → 16:26:03), the start-up time of a Spring service on the laptop |
| Error codes | 503 (9,493), 502 (35), 500 (1): fast refusals, never a wrong decision |
| Recovery | automatic (ReplicaSet recreates the pod, readiness probe gates the traffic) |

### Interpretation

- Killing a component that is **not** on the synchronous path (notification, audit) is invisible to clients.
- Killing the **only replica** of a component on the path (frontend, customer-service) interrupts the service for the time
  a new pod needs to start (40 s here). The platform recovers on its own, and the error is explicit (`503`), never a silent
  approval. The error rate by request count (80 %) is inflated: refused requests return in a few milliseconds, so k6 sends
  many more of them during the outage than during normal operation.
- This is why the `prod` overlay runs **at least 2 replicas** per service with a PodDisruptionBudget and anti-affinity:
  losing one pod then leaves a ready replica behind the Service. A rerun with 2–3 replicas per service saturated the
  laptop (the load generator could not finish its set-up), so that configuration is not measured here.
- Rolling updates, which replace pods one at a time with `maxUnavailable: 0`, were measured with **0 failed requests**
  ([`k8s-validation.md`](k8s-validation.md), run 1).
