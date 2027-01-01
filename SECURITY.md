# Security Policy

## Supported versions

Only the `main` branch is maintained; security fixes are not back-ported to older tags.

## Reporting a vulnerability

Do **not** open a public issue. Use GitHub's private
[security advisory](../../security/advisories/new) form, or contact the DevSecOps owner directly.
We acknowledge a report within 3 working days.

## Controls in place

The full list, with the place each control lives and the evidence, is in
[`docs/security/controls-matrix.md`](docs/security/controls-matrix.md); the threat model (STRIDE) is in
[`docs/security/threat-model.md`](docs/security/threat-model.md) and the pipeline design in
[`docs/security/security-pipeline.md`](docs/security/security-pipeline.md).

| Layer | Control | Tool |
| :--- | :--- | :--- |
| Code | SAST on every push / PR | CodeQL (Java, JS/TS, Python, Actions), Semgrep, SonarCloud |
| Secrets | Full-history scan, pre-commit hook | Gitleaks |
| Dependencies | SCA, new vulnerable dependencies blocked in PRs, weekly updates | OWASP Dependency-Check, npm audit, pip-audit, Dependency Review, Dependabot |
| Containers | Dockerfile lint, image scan (gate on HIGH/CRITICAL), SBOM, keyless signature, SLSA provenance | hadolint, Trivy, Syft (CycloneDX), cosign, attest-build-provenance |
| IaC | Kubernetes / Docker / workflow scans | kubeconform, kube-linter, Checkov, Trivy config, actionlint |
| Runtime tests | DAST on the deployed stack, e2e and load smoke | OWASP ZAP baseline, e2e script, k6 |
| Supply chain | Actions pinned by commit SHA, base images pinned by digest, OpenSSF score | Scorecard |
| Cluster | Pod Security `restricted`, RBAC, default-deny NetworkPolicies, admission policies (non-root, no `:latest`, limits, probes, allowed registries, signed images), Sealed Secrets, continuous image scanning | PSA, Kyverno, Sealed Secrets, Trivy Operator (Falco optional) |
| Application | HS256 JWT (secret without default), BCrypt, per-IP rate limits on login and registration, BOLA checks, gateway identity relay (client headers discarded), X-Service-Token between services, idempotency keys, append-only audit | Spring Security |
| Run (SIEM / SOAR) | security alert rules on gateway 401/403/429 and Trivy findings; playbook writes every firing security alert as SECURITY_INCIDENT in the audit trail | Prometheus, Alertmanager, alert-sink |

Container defaults: non-root user, read-only root filesystem, no privilege escalation, all capabilities
dropped, `seccompProfile: RuntimeDefault`, no secret in images or ConfigMaps.

## Evidence that the gates really block

[`docs/security/gate-evidence.md`](docs/security/gate-evidence.md) lists, for each gate, how to reproduce a
blocked change and what was observed. Admission refusals captured on a real cluster are in
[`docs/security/evidence/kyverno-denied.md`](docs/security/evidence/kyverno-denied.md).

## Known limits

- Accepted risk: `jjwt 0.12.6` (CVE-2026-142242, JWE decompression, no fixed version yet) is not reachable: only signed compact tokens (3 segments, ≤ 4 KiB) are passed to the parser. Suppressed in `backend/dependency-check-suppressions.xml` until 31/03/2027.
- Fixed on 26/12/2026: Spring Boot 4.1.2 → 4.1.4 (CVE-2026-59414 authorization bypass, Tomcat CVE-2026-118028, Spring Security CVE-2026-59273), found by the OWASP Dependency-Check gate.

- Accepted risk: `lightgbm 4.7.0` (CVE-2026-92786, no fixed version yet) is used only by the offline research scripts (`ml/src/ml`) and is installed in no container image; pip-audit ignores this single CVE for `ml/requirements.txt` only. Review again when a fix is published.

- Signature verification of images is `Enforce` in the prod and CI overlays and `Audit` in dev (local images are not signed).
- Falco is provided but disabled by default (kernel driver needed, heavy for a laptop cluster).
- The Docker Compose profile is for development only: random local secrets, no TLS.
