# Équipe et répartition des rôles

Projet de 5 personnes. Chaque rôle couvre une partie des 11 tâches de l'énoncé.

| Rôle | Intitulé | Périmètre | Tâches |
| :--- | :--- | :--- | :---: |
| Back-end | **Ingénieure Back-end — Microservices Spring Boot** | 7 microservices (gateway, authentification, clients et comptes, transactions, risque et revue humaine, notifications, audit), contrat d'API de l'équipe (`/api/v1`), bases de données (Flyway), tests unitaires et d'intégration | 1 |
| Front-end | **Développeur·se Front-end — Interface React** | console web : connexion, tableaux de bord, transactions, file de revue, visualisations | 7 (UI) |
| Machine learning | **Data Scientist — Modélisation et validation statistique** | benchmark de 5 modèles, validation statistique (Friedman, Wilcoxon-Holm), calibration, incertitude (conformal), projections PCA / t-SNE / UMAP | 2, 3, 4, 7 |
| MLOps | **Ingénieure MLOps — Cycle de vie du modèle** | suivi des expériences et registre MLflow, pipeline reproductible, mise en production du modèle | 5, 6 |
| DevSecOps / Plateforme | **Ingénieur DevSecOps & Plateforme Cloud-Native — Intégration et livraison** | tout le reste : voir le détail ci-dessous | 8, 9, 10, 11 + intégration |

## Détail du rôle DevSecOps & Plateforme Cloud-Native (Hassan)

Ce rôle dépasse le DevSecOps strict. Il recouvre cinq métiers reconnus dans l'industrie :

### 1. DevSecOps — chaîne de livraison sécurisée (tâche 11)
- CI/CD GitHub Actions : build, tests, analyse de code (CodeQL, Semgrep, SonarCloud), secrets (Gitleaks), dépendances
  (Dependency-Check, npm audit, pip-audit, Dependency Review), images (Trivy), Dockerfiles (hadolint, Checkov),
  manifests (kubeconform, kube-linter, Checkov, Trivy config), DAST (OWASP ZAP).
- Chaîne d'approvisionnement : SBOM, signature des images (cosign), provenance SLSA, actions épinglées par SHA,
  images de base épinglées par digest, Dependabot, OpenSSF Scorecard.
- Déploiement de test automatique, tests de bout en bout, test de charge, **rollback automatique** en cas d'échec.
- Preuves que les gates bloquent (`docs/security/gate-evidence.md`).

### 2. Platform Engineering / Cloud-Native — Kubernetes (tâches 8, 9)
- Conteneurisation de tous les services (images durcies : non-root, système de fichiers en lecture seule).
- Docker Compose pour le développement, Kubernetes (kind) avec kustomize `base` + overlays `dev` / `prod` / `ci`.
- Autoscaling (HPA), PodDisruptionBudget, probes, rolling update sans coupure, rollback, ingress, StatefulSets
  PostgreSQL et MLflow, Job du pipeline MLflow.

### 3. SRE — Observabilité, fiabilité, performance (tâches 9, 10)
- Prometheus, Grafana (10 dashboards as code), Alertmanager, 18 règles d'alerte testées (CPU > 80 %, réponse > 2 s,
  erreurs > 5 %, incertitude ML, panne de pod, service arrêté…), runbook par alerte.
- Tests de charge k6 (Normal → High → Overload → Recovery) et tests de panne, résultats mesurés
  (`docs/experiments/RESULTS.md`). Correction trouvée par la charge : saturation des connexions PostgreSQL.

### 4. SecOps — sécurité en exploitation
- Durcissement du cluster : Pod Security `restricted`, RBAC, NetworkPolicies default-deny, Kyverno (images signées,
  non-root, pas de `:latest`, limites, probes), Sealed Secrets, Trivy Operator.
- **SIEM** : centralisation des signaux de sécurité et règles d'alerte (401, 403, 429, vulnérabilités critiques).
- **SOAR** : playbook automatique qui enregistre chaque alerte de sécurité comme incident dans le journal d'audit.
- Modèle de menaces STRIDE, matrice OWASP Top 10 / API Top 10 / SLSA, `SECURITY.md`.

### 5. Intégration et Release Management
- Intégration du back-end de l'équipe avec le front-end, le service ML et l'infrastructure, selon le contrat d'API.
- Corrections d'intégration (relais d'identité au gateway, audit des décisions, secrets sans valeur par défaut,
  build Maven), adaptation du front-end et des tests de bout en bout (48/48 sur Kubernetes).
- Industrialisation MLOps : conteneurisation et déploiement de MLflow et de ml-serving, Job Kubernetes du pipeline,
  pont entre les transactions de la plateforme et le modèle (voir `docs/reports/riskpulse_mlops_detaille.pdf`).
- Documentation : README (rapport), runbook, script de démonstration.

> Note : « Cloud-Native » désigne les technologies du cloud (conteneurs, Kubernetes, CI/CD, observabilité) exécutées ici
> sur un cluster local. Le projet est portable vers un cloud public (EKS, GKE, AKS) sans changement d'architecture.
