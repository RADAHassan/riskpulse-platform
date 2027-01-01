# Platform contracts

Platform conventions: ports, images, environment variables, metrics and the ml-serving schemas. The business API is defined by the team contract (`docs/architecture/api-documentation/`).
Every component (backend, mlops, frontend, infra) **must** conform to this folder.

| File | Content |
| :--- | :--- |
| [`services.md`](services.md) | Ports, images, databases, environment variables, health endpoints |
| [`endpoints.md`](endpoints.md) | Public API (through the gateway) and internal APIs, roles and ownership rules |
| [`metrics.md`](metrics.md) | Prometheus metric names exposed by each component |
| [`predict-request.schema.json`](predict-request.schema.json) | ml-serving `POST /predict` request (ULB format; platform format in `endpoints.md`) |
| [`predict-response.schema.json`](predict-response.schema.json) | ml-serving `POST /predict` response |
