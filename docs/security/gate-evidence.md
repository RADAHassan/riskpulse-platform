# Evidence that the security gates block

Each gate below must turn a pull request red, or refuse a deployment. The table lists how to trigger it with a
throw-away branch and what was **really observed**. "Observed on kind" means the command was run against the local
cluster. "To capture on GitHub" means the branch / pull request still has to be opened by the repository owner:
the procedure is ready, but no result is claimed here until the run exists.

| # | Gate | Where | How to trigger it (throw-away branch) | Expected result | Status |
| :---: | :--- | :--- | :--- | :--- | :--- |
| 1 | Secret scan (Gitleaks) | `security.yml`, pre-commit | add a random high-entropy `api_secret_key = "..."` line to a file | job **Secret scan (Gitleaks)** fails, PR blocked | To capture on GitHub |
| 2 | Vulnerable dependency (Dependency review / Trivy fs / OWASP DC / npm audit) | `security.yml`, `sca.yml` | downgrade a dependency to a version with a known HIGH/CRITICAL CVE (e.g. `lodash@4.17.15` in `frontend/package.json`) | **Dependency review** fails on HIGH, **npm audit** fails | To capture on GitHub |
| 3 | Root / unpinned Dockerfile (hadolint, Checkov) | `delivery.yml` → `dockerfile-lint`, `iac` | remove `USER 10001` or use `FROM node:latest` in `frontend/Dockerfile` | hadolint `DL3007` / Checkov `CKV_DOCKER_3` fail | To capture on GitHub |
| 4 | Manifest without limits (kube-linter, Checkov, Kyverno) | `delivery.yml` → `iac`, admission | delete `resources.limits` of a Deployment in `infra/k8s/base` | kube-linter `unset-cpu-requirements`, Kyverno `riskpulse-require-resources` | **Observed on kind** (Kyverno), CI to capture |
| 5 | Unsigned / non-compliant image refused at admission | Kyverno `ImageValidatingPolicy` (Enforce in prod/CI, Audit in dev), `ValidatingPolicy` | `kubectl apply` a pod with `:latest`, a foreign registry, root user or no probes | request **denied** with the policy message | **Observed on kind**, see below |
| 6 | Image with HIGH/CRITICAL fixable CVE (Trivy image) | `delivery.yml` → `images` | build from an old base image | image job fails, nothing is pushed or signed | To capture on GitHub |
| 7 | DAST (OWASP ZAP) | `delivery.yml` | — (runs on every deployment) | High alert fails the gate | To capture on GitHub |
| 8 | Failed integration tests → automatic rollback | `delivery.yml` → `kubectl rollout undo` | break an endpoint used by `scripts/e2e.sh` | e2e red, rollback step runs | To capture on GitHub |

## Observed on the kind cluster

Pod Security Admission (`restricted`) refuses root and privileged pods before Kyverno even sees them; Kyverno then
refuses pods that pass PSA but break the platform rules (tag `:latest`, registry not allowed, no limits, no probes,
writable root filesystem). Full messages: [`evidence/kyverno-denied.md`](evidence/kyverno-denied.md).

```text
admission webhook "vpol.validate.kyverno.svc-fail" denied the request:
  Policy riskpulse-disallow-latest-tag failed: The :latest tag is forbidden: use an immutable tag or digest.
admission webhook "vpol.validate.kyverno.svc-fail-finegrained-riskpulse-require-probes" denied the request:
  Policy riskpulse-require-probes failed: Liveness and readiness probes are required on every container.
pods "bad-priv" is forbidden: violates PodSecurity "restricted:latest": privileged ...
```

Kyverno policy unit tests (`kyverno test infra/k8s/security/kyverno/tests`): 23 checks pass (run through the
pinned Kyverno CLI image). Prometheus alert rules, including the SIEM rules: `promtool test rules` succeeds.

## SIEM → SOAR, observed on kind (25/12/2026)

1. About 63 unauthenticated requests per minute were sent to the gateway for 4.5 minutes (308 × `401`).
2. Prometheus: `AuthFailureSpike` **firing** (rule `sum(rate(...status="401"...[5m])) * 60 > 30` for 2 min).
3. Alertmanager delivered it to `alert-sink`; the playbook answered `record-security-incident → audited (202)`.
4. The admin API returns the incident (`GET /api/v1/audit/events?eventType=SECURITY_INCIDENT`):
   [`evidence/soar-incident.json`](evidence/soar-incident.json) — `sourceService: soar-playbook`, `actorRole: SYSTEM`,
   `alertname: AuthFailureSpike`, `category: siem`.

## How to capture the GitHub evidence (owner, ~15 minutes)

```bash
git switch -c test/gate-secret main
echo "api_secret_key = \"$(openssl rand -base64 30)\"" > leak.txt   # random, high-entropy fake secret
git add leak.txt && git commit -m "test: gate must block a secret" && git push -u origin test/gate-secret
# open the pull request, take a screenshot of the red check, close the PR and delete the branch
```

Repeat with gates 2 and 3 (one branch each), then save the screenshots as `docs/screenshots/19-blocked-pr.png` and
update the "Status" column above with the run links.
