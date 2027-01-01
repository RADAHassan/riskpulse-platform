# Metrics contract

| Metric | Type | Emitted by | Labels |
| :--- | :--- | :--- | :--- |
| `riskpulse_ml_inference_seconds` | histogram | ml-serving | – |
| `riskpulse_ml_prediction_uncertainty` | histogram | ml-serving | – |
| `riskpulse_ml_predictions_total` | counter | ml-serving | `decision` |
| `riskpulse_ml_human_review_total` | counter | ml-serving | – |
| `riskpulse_ml_model_info` | gauge (=1) | ml-serving | `version`, `source` |
| `fintech_transactions_created_total` | counter | transaction-service | `type`, `status` |
| `fintech_risk_decisions_total` | counter | risk-service | `decision` (APPROVE, BLOCK, REVIEW), `reason` |
| `fintech_risk_ml_fallback_total` | counter | risk-service | `reason` (timeout, error, circuit_open, invalid_response) |
| `fintech_risk_ml_call_seconds` | histogram | risk-service | `outcome` |
| `fintech_risk_audit_failed_total` | counter | risk-service | `event` |
| `fintech_risk_reviews_pending` | gauge | risk-service | – |
| `http_server_requests_seconds_*` | histogram | Spring (Micrometer) | `uri`, `status`, `method` |
| `http_request_duration_seconds_*` / `http_requests_total` | histogram/counter | ml-serving | `handler`, `status` |
| `resilience4j_circuitbreaker_*` | gauge | risk-service | `name`, `state` |
