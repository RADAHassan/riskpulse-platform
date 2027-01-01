"""Generate docs/reports/riskpulse_avancement.pdf — short progress report in French."""

import subprocess
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
HTML = ROOT / "docs" / "reports" / "riskpulse_avancement.html"
PDF = ROOT / "docs" / "reports" / "riskpulse_avancement.pdf"

PHASES = [
    ("0", "Fondations (contrats, hooks, gitleaks)", 90, "Écrit. Hooks pre-commit jamais installés ni lancés."),
    ("1", "Correction ML + packaging", 100, "Vérifié : 10 tests pytest."),
    ("2", "MLOps / pipeline MLflow", 90, "Vérifié de bout en bout sur un MLflow local (SQLite). Pas encore sur PostgreSQL / Compose / K8s."),
    ("3", "Serving FastAPI", 90, "Vérifié : 25 tests, 92 % de couverture. Image Docker à reconstruire."),
    ("4", "Backend Spring Boot (8 modules)", 100, "Vérifié : mvn verify vert, ~105 tests (Testcontainers, accès BOLA)."),
    ("5", "Frontend React", 95, "Vérifié : lint, 24 tests, build. Jamais ouvert contre la vraie stack."),
    ("6", "Stack Docker Compose + e2e", 55, "Fichiers et scripts écrits, images construites. Stack jamais démarrée, e2e jamais lancé."),
    ("7", "Kubernetes (kind, kustomize, HPA)", 35, "Manifestes générés (57 objets). Aucun cluster créé, aucun rolling update / rollback."),
    ("8", "Observabilité (Prometheus, Grafana)", 55, "Règles d'alerte validées par promtool (15 règles, 6 tests). Dashboards générés, jamais chargés."),
    ("9", "CI/CD sécurisé", 5, "Seuls security.yml (existant) et ml-ci.yml corrigé. Presque tout reste à faire."),
    ("10", "Sécurité cluster / runtime", 45, "Policies Kyverno testées hors ligne (23 vérifications). NetworkPolicies, RBAC, opérateurs : écrits, non appliqués."),
    ("11", "Tests de charge + haute disponibilité", 0, "Pas commencé."),
    ("12", "Preuves DevSecOps (STRIDE, matrice, preuves de gates)", 0, "Pas commencé."),
    ("13", "Rapport final, runbook, script de démo", 15, "Deux PDF courts seulement (architecture backend, bilan)."),
]

TXT = """<!doctype html><html><head><meta charset="utf-8"><style>
@page { size: A4; margin: 14mm; }
body { font-family: 'Segoe UI', Arial, sans-serif; font-size: 12px; color:#0f172a; line-height:1.45 }
h1 { font-size: 22px; margin:0 } h2 { font-size: 15px; border-bottom:2px solid #1f5fbf; padding-bottom:2px; margin:16px 0 6px }
table { border-collapse:collapse; width:100% } th,td { border:1px solid #cbd5e1; padding:3px 6px; text-align:left; vertical-align:top } th { background:#eff6ff }
.muted { color:#64748b } .bar { background:#e2e8f0; border-radius:4px; height:12px; width:110px; display:inline-block; vertical-align:middle } .bar i { display:block; height:12px; border-radius:4px; background:#1f5fbf }
.box { border:1px solid #cbd5e1; border-left:4px solid #1f5fbf; padding:6px 10px; background:#f8fafc } li { margin:2px 0 }
</style></head><body>
<h1>RiskPulse — Avancement du projet</h1>
<p class="muted">Branche <code>feat/full-platform</code>. Sont distingués ce qui est écrit et ce qui a été vérifié par exécution.</p>
<div class="box"><b>Global : environ 50 % du travail est écrit, environ 40 % est vérifié en exécution réelle.</b><br>
Le cœur (ML, MLflow, FastAPI, backend Spring, frontend) est terminé et testé (~170 contrôles automatiques).
L'infrastructure (Compose, Kubernetes, monitoring, sécurité cluster) est écrite mais pas encore lancée.
La CI/CD sécurisée, les tests de charge, les preuves DevSecOps et le rapport final restent à faire.</div>
<h2>1. Avancement par phase</h2>
<table><tr><th style="width:30px">#</th><th>Phase</th><th style="width:150px;white-space:nowrap">Avancement</th><th>État</th></tr>__ROWS__</table>
<h2>2. Ce qui a été fait jusqu'à présent (détail)</h2>
<p><b>Correction ML.</b> Le module <code>autoencoder</code> supprimé de l'historique a été restauré et <code>torch</code> (CPU) ajouté aux dépendances. Un second bug, non listé au départ, a été trouvé et corrigé : XGBoost 3.4.1 ne relisait pas la section de configuration du modèle livré. Un chargeur tolérant (<code>bundle_io.py</code>) recharge les 220 arbres, avec des prédictions inchangées. <code>ml-ci.yml</code> n'ignore plus les erreurs et lance pytest (10 tests).</p>
<p><b>MLOps.</b> Pipeline en 5 étapes (entraînement, évaluation, validation statistique, registre, déploiement), un script par étape et un orchestrateur. Deux modes : <i>import</i> (sans jeu de données, journalise les résultats et le modèle existants) et <i>train</i>. Cinq gates de promotion : aucun concurrent significativement meilleur (Holm), calibration qui améliore le Brier, couverture conforme, latence, test de Friedman. Le modèle <code>riskpulse-fraud</code> reçoit l'alias <code>champion</code> seulement si tout passe. Exécuté pour de vrai : versions 1 puis 2 enregistrées, le serving a rechargé le champion. Les chiffres viennent uniquement des artefacts existants.</p>
<p><b>Serving FastAPI.</b> Endpoints <code>/predict</code>, <code>/predict/batch</code>, <code>/model/*</code>, <code>/projections</code>, santé et métriques Prometheus (<code>riskpulse_ml_*</code>). Clé de service, schéma strict (28 variables finies), limites de taille. Un bug découvert par les tests (payload <code>NaN</code> qui faisait planter la réponse) a été corrigé. 25 tests, 92 % de couverture. Repli automatique sur le modèle local si MLflow est indisponible.</p>
<p><b>Backend Spring Boot (Boot 4.2, Java 21).</b> Huit modules :</p>
<ul>
<li><b>common</b> : sécurité resource-server, filtre clé de service, erreurs RFC 7807, masquage des logs, client d'audit.</li>
<li><b>api-gateway</b> : validation JWT, rôles, limitation de débit (IP, utilisateur, login), en-têtes de sécurité, CORS restreint, limite de taille, OpenAPI.</li>
<li><b>auth-service</b> : JWT RS256 de 15 min, refresh token rotatif avec détection de rejeu, verrouillage après échecs, BCrypt, JWKS avec rotation de clé.</li>
<li><b>customer-service</b> et <b>notification-service</b> : contrôle d'accès par rôle et par propriétaire (protection BOLA/IDOR).</li>
<li><b>transaction-service</b> : soumission, simulateur administrateur, métrique <code>riskpulse_transactions_total</code>.</li>
<li><b>risk-service</b> : client ml-serving avec timeout, retry et circuit breaker (Resilience4j), politique de décision, file de revue humaine. Une prédiction incertaine n'est jamais refusée automatiquement et une panne du ML envoie en revue humaine, jamais en approbation.</li>
<li><b>audit-service</b> : journal en ajout seul (trigger PostgreSQL) avec chaîne de hachage SHA-256 vérifiable.</li></ul>
<p>Environ 105 tests (unitaires, WebMvc, Testcontainers PostgreSQL), <code>mvn verify</code> vert sur tous les modules.</p>
<p><b>Frontend React.</b> Connexion avec rafraîchissement du jeton, tableau de bord, transactions (soumission et simulateur), file de revue (approuver/rejeter), clients, audit, page Modèle (benchmark, tests statistiques, calibration), visualisations PCA/t-SNE/UMAP interactives, liens Grafana. Lint, 24 tests et build OK, image nginx non-root avec CSP.</p>
<p><b>Infrastructure (écrite).</b> Docker Compose complet avec secrets aléatoires et test e2e (<code>e2e.ps1</code>/<code>e2e.sh</code>) ; manifestes Kubernetes durcis (non-root, système de fichiers en lecture seule, probes, limites, HPA à 70 %, PDB, rolling update sans indisponibilité) avec overlays dev et prod ; monitoring Helm, 15 règles d'alerte aux seuils du sujet (validées par promtool), 10 dashboards Grafana ; sécurité du cluster : NetworkPolicies en refus par défaut, RBAC minimal, policies Kyverno (23 tests hors ligne), Sealed Secrets, Trivy Operator, Falco optionnel.</p>
<p><b>Documentation et dépôt.</b> Contrats d'API, PDF d'architecture backend (diagrammes de composants, séquence, décision, modèle de domaine, sécurité), bilans PDF, README MLOps (pipeline, serving, MLflow). Le travail est poussé sur GitHub sans mention de co-auteur automatique, avec Saida MAARIR créditée sur la partie MLOps.</p>
<h2>3. Ce qui reste à faire (par ordre de priorité)</h2>
<ol>
<li><b>Lancer la stack Docker Compose et le test e2e</b> : prouver le flux complet (connexion, simulateur, décisions, revue humaine, audit, métriques) ; déclencher une vraie alerte.</li>
<li><b>Kubernetes sur kind</b> : créer le cluster, déployer, montrer 2 réplicas et HPA, faire un vrai rolling update puis un rollback (<code>docs/experiments/k8s-validation.md</code>).</li>
<li><b>Monitoring et sécurité cluster en vrai</b> : kube-prometheus-stack, dashboards, Kyverno, NetworkPolicies, Trivy Operator, Sealed Secrets.</li>
<li><b>CI/CD sécurisé (le plus gros morceau)</b> : build/tests, CodeQL, Semgrep, SonarCloud, Trivy, Dependency-Check, Gitleaks, hadolint, Checkov, SBOM, signature cosign, provenance SLSA, déploiement kind, OWASP ZAP, tests d'intégration, rollback automatique, Scorecard, release.</li>
<li><b>Charge et haute disponibilité</b> : k6 (normal, élevé, surcharge, récupération), pannes (pods tués, scale à 0, drain d'un nœud), résultats chiffrés.</li>
<li><b>Preuves DevSecOps</b> : STRIDE, matrice des contrôles (OWASP, SLSA), PR de test qui prouvent que les gates bloquent, SECURITY.md.</li>
<li><b>Rapport final</b> : README complet, runbook, script de démo de 5 minutes, liste des captures.</li></ol>
<h2>4. Côté GitHub / équipe</h2>
<ul>
<li>Le travail est sur GitHub (branche <code>feat/full-platform</code>), les commits sont signés RADAHassan.</li>
<li>Partie MLOps : trois commits de documentation (<code>mlops/pipeline</code>, <code>mlops/serving</code>, <code>mlops/mlflow</code>) avec Saida MAARIR en co-autrice, plus son propre commit (ligne « Maintainer » dans <code>mlops/README.md</code>) fusionné via les pull requests #6 et #7.</li>
<li>Les trois commits de documentation sont encore locaux tant qu'ils n'ont pas été poussés.</li></ul>
<h2>5. Actions à faire par Hassan</h2>
<ul>
<li><code>gh auth login</code> ; installer <code>cosign</code> (<code>winget install Sigstore.Cosign</code>).</li>
<li>GitHub : secret <code>SONAR_TOKEN</code>, packages GHCR en public, protection de la branche <code>main</code>, activer le « Dependency graph » (le check Dependency review échoue sans lui).</li>
<li>Ajouter le jeu de données ULB dans <code>ml/data/creditcard.csv</code> pour le mode <i>train</i> réel.</li>
<li>Prendre les captures d'écran et enregistrer la démo de 5 minutes.</li></ul>
<h2>6. Points d'attention</h2>
<ul>
<li>Réseau instable pendant les builds Docker : relancer les commandes qui échouent.</li>
<li><code>ml/README.md</code> donne une trustworthiness PCA de 0,7064 alors que le fichier de projections contient 0,6831 : à signaler dans le rapport final (aucun chiffre ML n'a été modifié).</li>
<li>Les données de démonstration sont synthétiques (jeu ULB absent du dépôt).</li></ul>
</body></html>"""


def main() -> None:
    rows = "".join(
        f'<tr><td>{n}</td><td>{name}</td><td style="white-space:nowrap"><span class="bar"><i style="width:{p}%"></i></span> {p} %</td><td>{note}</td></tr>'
        for n, name, p, note in PHASES)
    HTML.write_text(TXT.replace("__ROWS__", rows), encoding="utf-8")
    edge = next(p for p in (r"C:\Program Files (x86)\Microsoft\Edge\Application\msedge.exe",
                            r"C:\Program Files\Microsoft\Edge\Application\msedge.exe") if Path(p).exists())
    subprocess.run([edge, "--headless=new", "--disable-gpu", "--no-pdf-header-footer",
                    f"--print-to-pdf={PDF}", HTML.as_uri()], check=True, timeout=120)
    HTML.unlink()
    print(PDF)


if __name__ == "__main__":
    main()
