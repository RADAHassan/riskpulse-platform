# Security pipeline (shift-left, every control is a blocking gate)

```mermaid
flowchart LR
  A["pre-commit<br/>gitleaks, hadolint, ruff, eslint"] --> B["Build + tests + coverage<br/>(Maven matrix, npm, pytest)"]
  B --> C["SAST<br/>CodeQL, Semgrep, SonarCloud"]
  B --> D["SCA<br/>Dependency-Check, npm audit, pip-audit, Trivy fs, Dependency Review"]
  B --> E["Secrets<br/>Gitleaks (full history)"]
  C & D & E --> F["hadolint"]
  F --> G["Image build"] --> H["Trivy image gate"] --> I["SBOM CycloneDX"]
  I --> J["Push GHCR + cosign keyless + SLSA provenance"]
  J --> K["IaC scan<br/>kubeconform, kube-linter, Trivy config, Checkov"]
  K --> L["Deploy on kind<br/>Kyverno verifyImages = Enforce"]
  L --> M["DAST<br/>OWASP ZAP baseline + API scan"]
  M --> N["Integration<br/>e2e.sh + k6 smoke"]
  N -->|failure| R["Automatic rollback<br/>kubectl rollout undo"]
  N --> S["Summary table"]
```

| Control | Tool | Stage / workflow | Blocking threshold | Where to see the result |
| :-- | :-- | :-- | :-- | :-- |
| Secrets in code and history | Gitleaks (`.gitleaks.toml`) | pre-commit + `security.yml` | any finding | PR check, Security tab |
| Secrets (filesystem) | Trivy fs | `security.yml` | CRITICAL fixed | Security tab (SARIF `trivy-fs`) |
| New vulnerable dependency | Dependency Review | `security.yml` (PR) | severity high | PR comment |
| Build, unit, WebMvc, Testcontainers tests | Maven, Vitest, pytest | `build-test.yml` | any failure; JaCoCo ≥ 60 % lines, serving ≥ 80 % | Checks, artifacts `jacoco-*` |
| SAST | CodeQL (java, js/ts, python) | `sast.yml` | alerts at high severity (code scanning rule) | Security tab |
| SAST | Semgrep (`owasp-top-ten`, java, python, react) | `sast.yml` | any ERROR finding | Security tab (SARIF `semgrep`) |
| Quality gate | SonarCloud | `sast.yml` | 0 vulnerabilities, hotspots reviewed, new-code coverage ≥ 70 % (skipped without `SONAR_TOKEN`) | SonarCloud |
| SCA Java | OWASP Dependency-Check | `sca.yml` | CVSS ≥ 7 | artifact `dependency-check-report` |
| SCA JS / Python | `npm audit`, `pip-audit` | `sca.yml` | high / any | job log |
| Dockerfile quality | hadolint (`.hadolint.yaml`) | `delivery.yml` | any warning | job log |
| Image vulnerabilities | Trivy image | `delivery.yml` | CRITICAL, or HIGH with a fix | artifact `findings-image-*`, summary |
| SBOM | Anchore/Syft CycloneDX | `delivery.yml` | must be produced | artifact `sbom-*` |
| Signature | cosign keyless (GitHub OIDC) | `delivery.yml` | must succeed; verified again by Kyverno and `release.yml` | Rekor transparency log |
| Provenance | `attest-build-provenance` (SLSA) | `delivery.yml` | must succeed | repository Attestations |
| IaC | kubeconform, kube-linter, Trivy config, Checkov | `delivery.yml` | any error / CRITICAL-HIGH | job log, artifact `findings-iac` |
| Admission control | Kyverno (CEL) incl. `verifyImages` | cluster (deploy job) | pod rejected | `kubectl` error message |
| DAST | OWASP ZAP baseline + API scan (OpenAPI) | `delivery.yml` | any High alert | artifacts `zap-*` |
| Integration | `scripts/e2e.sh`, k6 smoke | `delivery.yml` | any failed check; p95 < 2 s, errors < 5 % | job log |
| Rollback | `kubectl rollout undo` | `delivery.yml` (`if: failure()`) | automatic | job log |
| Pipeline hygiene | harden-runner (audit), pinned SHAs, minimal `permissions`, no `pull_request_target`, OpenSSF Scorecard | all workflows, `scorecard.yml` | — | Scorecard badge / Security tab |
| Release integrity | cosign verify | `release.yml` (tag `platform-v*`) | signature must verify | release job |

Fork pull requests: they build and scan only (no push, signing, cluster, nor secrets). `SONAR_TOKEN` and `NVD_API_KEY` are optional; the jobs skip cleanly when absent.
