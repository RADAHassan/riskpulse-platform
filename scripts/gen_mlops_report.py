"""Generate docs/reports/riskpulse_mlops_detaille.pdf (French, detailed MLOps report) with Edge headless.

    python scripts/gen_mlops_report.py

Every number comes from ml/artifacts/* or from measured runs documented in docs/experiments/.
"""

from __future__ import annotations

import subprocess
import tempfile
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
PDF = ROOT / "docs" / "reports" / "riskpulse_mlops_detaille.pdf"

CSS = """
@page { size: A4; margin: 16mm 15mm 16mm 15mm; }
body { font-family: 'Segoe UI', Arial, sans-serif; font-size: 10.2pt; color: #1f2933; line-height: 1.45; }
h1 { font-size: 21pt; color: #0b3c5d; margin: 0 0 4px; }
h2 { font-size: 13.5pt; color: #0b3c5d; border-bottom: 2px solid #d9e2ec; padding-bottom: 3px; margin: 20px 0 8px; page-break-after: avoid; }
h3 { font-size: 11pt; color: #243b53; margin: 12px 0 5px; page-break-after: avoid; }
.sub { color: #52606d; font-size: 10.5pt; margin-bottom: 14px; }
table { border-collapse: collapse; width: 100%; margin: 6px 0 10px; font-size: 9.2pt; page-break-inside: avoid; }
th { background: #0b3c5d; color: #fff; text-align: left; padding: 5px 6px; font-weight: 600; }
td { border-bottom: 1px solid #e4e7eb; padding: 4px 6px; vertical-align: top; }
tr:nth-child(even) td { background: #f5f7fa; }
code { font-family: Consolas, monospace; font-size: 8.8pt; background: #f0f4f8; padding: 0 3px; border-radius: 3px; }
pre { font-family: Consolas, monospace; font-size: 8.5pt; background: #f0f4f8; padding: 8px; border-radius: 4px; white-space: pre-wrap; }
.box { border-left: 4px solid #2f80ed; background: #f0f6ff; padding: 7px 10px; margin: 8px 0; }
.ok { color: #1e7e34; font-weight: 600; }
.kpis { display: flex; gap: 8px; margin: 8px 0 12px; }
.kpi { flex: 1; border: 1px solid #d9e2ec; border-radius: 6px; padding: 7px; text-align: center; }
.kpi b { display: block; font-size: 15pt; color: #0b3c5d; }
.kpi span { font-size: 8.5pt; color: #52606d; }
ul { margin: 4px 0 8px 18px; padding: 0; } li { margin: 2px 0; }
.break { page-break-before: always; }
"""

ARCH_SVG = """
<svg viewBox="0 0 760 300" width="100%" xmlns="http://www.w3.org/2000/svg" font-family="Segoe UI, Arial" font-size="11">
  <defs><marker id="a" viewBox="0 0 10 10" refX="9" refY="5" markerWidth="7" markerHeight="7" orient="auto">
    <path d="M0,0 L10,5 L0,10 z" fill="#486581"/></marker></defs>
  <g fill="#fff" stroke="#486581" stroke-width="1.3">
    <rect x="10" y="20" width="135" height="50" rx="6"/>
    <rect x="10" y="95" width="135" height="50" rx="6"/>
    <rect x="200" y="20" width="250" height="125" rx="8" fill="#f0f6ff"/>
    <rect x="510" y="20" width="235" height="55" rx="6"/>
    <rect x="510" y="95" width="235" height="50" rx="6"/>
    <rect x="200" y="200" width="160" height="60" rx="6" fill="#eefbf1"/>
    <rect x="410" y="200" width="160" height="60" rx="6"/>
    <rect x="610" y="200" width="135" height="60" rx="6"/>
  </g>
  <g fill="#102a43">
    <text x="22" y="40" font-weight="600">Artefacts ML</text><text x="22" y="56" font-size="9.5">ml/artifacts (bundle, stats)</text>
    <text x="22" y="115" font-weight="600">Dataset ULB</text><text x="22" y="131" font-size="9.5">mode train (optionnel)</text>
    <text x="212" y="40" font-weight="700">Pipeline MLflow (run parent + 5 runs)</text>
    <text x="212" y="60" font-size="10">1 Training  ·  2 Evaluation</text>
    <text x="212" y="78" font-size="10">3 Validation statistique (gates G1-G5)</text>
    <text x="212" y="96" font-size="10">4 Registry (champion / challenger)</text>
    <text x="212" y="114" font-size="10">5 Deployment (POST /model/reload)</text>
    <text x="212" y="134" font-size="9" fill="#52606d">Job Compose / Job Kubernetes</text>
    <text x="522" y="40" font-weight="600">MLflow Tracking + Registry</text><text x="522" y="56" font-size="9.5">backend PostgreSQL, artefacts proxifiés</text>
    <text x="522" y="70" font-size="9.5">riskpulse-fraud @champion</text>
    <text x="522" y="115" font-weight="600">Prometheus / Grafana</text><text x="522" y="131" font-size="9.5">métriques, 3 dashboards ML, alertes</text>
    <text x="212" y="222" font-weight="700">ml-serving (FastAPI)</text><text x="212" y="238" font-size="9.5">/predict · /model/* · /metrics</text>
    <text x="212" y="252" font-size="9.5">pont de features ULB</text>
    <text x="422" y="222" font-weight="600">risk-service</text><text x="422" y="238" font-size="9.5">seuils, disjoncteur,</text><text x="422" y="252" font-size="9.5">revue humaine</text>
    <text x="622" y="222" font-weight="600">api-gateway</text><text x="622" y="238" font-size="9.5">/api/v1/ml/** lecture</text><text x="622" y="252" font-size="9.5">(staff uniquement)</text>
  </g>
  <g stroke="#486581" stroke-width="1.4" fill="none" marker-end="url(#a)">
    <path d="M145,45 L198,45"/><path d="M145,120 L198,110"/>
    <path d="M450,48 L508,48"/><path d="M450,118 C480,170 300,160 280,198"/>
    <path d="M600,76 C600,170 320,160 300,198"/>
    <path d="M408,230 L362,230"/><path d="M608,230 L362,240"/>
    <path d="M300,200 C330,175 560,170 600,146"/>
  </g>
  <text x="455" y="40" font-size="9" fill="#486581">log, register</text>
  <text x="300" y="170" font-size="9" fill="#486581">reload</text>
  <text x="372" y="222" font-size="9" fill="#486581">/predict</text>
</svg>
"""


def html() -> str:
    return f"""<!DOCTYPE html><html lang="fr"><head><meta charset="utf-8"><title>RiskPulse — MLOps (rapport détaillé)</title>
<style>{CSS}</style></head><body>

<h1>RiskPulse — Partie MLOps</h1>
<div class="sub">Rapport détaillé · tâches 5 (pipeline MLflow) et 6 (mise en production du modèle) · décembre 2026<br>
Tous les chiffres proviennent de <code>ml/artifacts/*</code> ou de runs réels documentés dans <code>docs/experiments/</code>.</div>

<div class="kpis">
  <div class="kpi"><b>5</b><span>étapes de pipeline tracées dans MLflow</span></div>
  <div class="kpi"><b>5</b><span>gates de promotion (G1–G5)</span></div>
  <div class="kpi"><b>0,141 ms</b><span>latence d'inférence XGBoost (1 transaction)</span></div>
  <div class="kpi"><b>33 + 8</b><span>tests (serving 93 % couverture + pipeline)</span></div>
  <div class="kpi"><b>48/48</b><span>tests de bout en bout sur Kubernetes</span></div>
</div>

<h2>1. Objectif et périmètre</h2>
<p>Faire passer le modèle de détection de fraude de l'état « notebook de recherche » à un service de production :
<b>reproductible</b> (chaque modèle est traçable jusqu'à ses données, paramètres et métriques), <b>contrôlé</b>
(un modèle n'est mis en production que s'il passe des tests statistiques), <b>servi</b> par une API sécurisée,
<b>supervisé</b> et <b>déployé</b> automatiquement sur Docker Compose et Kubernetes.</p>
<table><tr><th>Exigence de l'énoncé</th><th>Réalisation</th></tr>
<tr><td>Tâche 5 — pipeline MLflow reproductible</td><td>Pipeline en 5 étapes (Training → Evaluation → Validation statistique → Registry → Deployment), chaque étape est un run MLflow imbriqué sous un run parent ; serveur MLflow avec backend PostgreSQL</td></tr>
<tr><td>Tâche 6 — servir le modèle</td><td>Service FastAPI <code>ml-serving</code> : probabilité calibrée, incertitude, décision, version du modèle ; chargement depuis le registre MLflow (alias <code>champion</code>)</td></tr>
<tr><td>Intégration à la plateforme</td><td>Appelé par risk-service (contrat d'API de l'équipe), lecture seule pour le personnel via le gateway, métriques Prometheus, alertes</td></tr></table>

<h2>2. Architecture MLOps</h2>
{ARCH_SVG}

<h2>3. Le pipeline MLflow, étape par étape</h2>
<p>Point d'entrée : <code>mlops/pipeline/run_pipeline.py</code>. Expérience MLflow <code>riskpulse-fraud</code>, un run parent
et un run imbriqué par étape. Deux modes : <code>import</code> (journalise le modèle livré par l'équipe ML sans réentraîner,
utilisé en démonstration et en CI) et <code>train</code> (réentraîne le modèle 29 variables à partir de <code>ml/data/creditcard.csv</code>).</p>
<table><tr><th>Étape</th><th>Script</th><th>Ce qui est enregistré dans MLflow</th></tr>
<tr><td>1. Training</td><td><code>train.py</code></td><td>hyperparamètres (XGBoost 220 arbres, profondeur 3, taux 0,1023), empreinte SHA-256 du bundle, bundle en artefact</td></tr>
<tr><td>2. Evaluation</td><td><code>evaluate.py</code></td><td>PR-AUC, ROC-AUC, F1, MCC, Brier brut / calibré, latence, figures, tableau du benchmark</td></tr>
<tr><td>3. Validation statistique</td><td><code>validate_stats.py</code></td><td>Friedman, Wilcoxon + Holm, résultat de chaque gate G1–G5</td></tr>
<tr><td>4. Registry</td><td><code>register.py</code></td><td>modèle pyfunc enregistré sous <code>riskpulse-fraud</code> ; alias <code>champion</code> si toutes les gates passent, sinon <code>challenger</code></td></tr>
<tr><td>5. Deployment</td><td><code>deploy.py</code></td><td>appel <code>POST /model/reload</code> sur ml-serving, puis vérification que la version servie est bien la nouvelle</td></tr></table>
<div class="box">Code de sortie <code>2</code> = gates échouées : le modèle est enregistré comme <code>challenger</code> et
<b>n'est pas déployé</b>. Le modèle en production reste l'ancien <code>champion</code>.</div>

<h2>4. Gates de promotion (le contrôle qualité avant production)</h2>
<table><tr><th>Gate</th><th>Règle</th><th>Valeur mesurée (artefacts)</th><th>Résultat</th></tr>
<tr><td>G1</td><td>Aucun concurrent significativement meilleur que XGBoost (p ajusté Holm &lt; 0,05 et PR-AUC moyenne supérieure)</td><td>XGBoost vs Random Forest p<sub>adj</sub> = 0,826 ; vs MLP et LR p<sub>adj</sub> = 1,000</td><td class="ok">passe</td></tr>
<tr><td>G2</td><td>La calibration isotonique réduit le score de Brier</td><td>0,004627 (brut) → 0,000526 (calibré)</td><td class="ok">passe</td></tr>
<tr><td>G3</td><td>Couverture conformal sur le bloc servi : légitimes ≥ 0,99, fraudes ≥ 0,80</td><td>0,9956 et 0,8182</td><td class="ok">passe</td></tr>
<tr><td>G4</td><td>Latence d'une transaction ≤ 1 ms</td><td>0,1411 ms</td><td class="ok">passe</td></tr>
<tr><td>G5</td><td>Le test omnibus de Friedman est enregistré</td><td>χ² = 21,28 ; p = 0,00028 (sans SVM : χ² = 1,92 ; p = 0,589)</td><td class="ok">passe</td></tr></table>
<p>Les gates sont testées avec injection d'échec (un modèle dégradé est bien refusé et enregistré comme <code>challenger</code>).</p>

<h2>5. Registre MLflow</h2>
<ul>
<li>Serveur MLflow 3.18 dans sa propre image (non-root, image de base épinglée par digest), backend <b>PostgreSQL</b>
(base <code>mlflow</code>, rôle dédié), artefacts proxifiés par le serveur (<code>--serve-artifacts</code>) : les clients n'ont pas besoin d'accès au stockage.</li>
<li>Modèle enregistré : <code>riskpulse-fraud</code> (format pyfunc). Alias <code>champion</code> = version servie, <code>challenger</code> = version refusée par une gate.</li>
<li>Contrôle d'hôte de MLflow 3 configuré (<code>MLFLOW_ALLOWED_HOSTS</code>) ; en Kubernetes les probes envoient l'en-tête <code>Host: mlflow:5000</code>.</li>
<li>Validé sur SQLite (local), PostgreSQL (Docker Compose) et Kubernetes (StatefulSet).</li>
</ul>

<h2 class="break">6. Service d'inférence ml-serving (FastAPI)</h2>
<h3>Chargement du modèle</h3>
<ol><li>Si MLflow est configuré : chargement de <code>models:/riskpulse-fraud@champion</code> (la version du registre est renvoyée dans chaque réponse).</li>
<li>Si MLflow est injoignable ou sans champion : repli sur le bundle local (<code>model_source: local-bundle</code>), le service reste disponible.</li>
<li><code>POST /model/reload</code> recharge le champion sans redémarrer (appelé par l'étape Deployment).</li></ol>
<h3>Points d'accès</h3>
<table><tr><th>Endpoint</th><th>Accès</th><th>Rôle</th></tr>
<tr><td><code>POST /predict</code></td><td>jeton de service (<code>X-Service-Token</code>)</td><td>deux formats : celui du contrat de l'équipe envoyé par risk-service (champs bancaires → <code>prediction</code>, <code>probability</code>, <code>uncertainty</code>, <code>modelVersion</code>, <code>inferenceTimeMs</code>) et le format ULB (<code>amount</code> + 28 variables)</td></tr>
<tr><td><code>POST /predict/batch</code></td><td>jeton de service</td><td>jusqu'à 256 transactions</td></tr>
<tr><td><code>GET /model/info</code>, <code>/model/report</code>, <code>/model/figures/*</code>, <code>/projections</code></td><td>jeton ; lecture seule pour le personnel via le gateway</td><td>version, benchmark, tests statistiques, calibration, PCA / t-SNE / UMAP affichés dans l'interface</td></tr>
<tr><td><code>/health/live</code>, <code>/health/ready</code>, <code>/metrics</code></td><td>libre (réseau interne)</td><td>probes Kubernetes et Prometheus</td></tr></table>
<h3>Pont entre les transactions de la plateforme et le modèle</h3>
<p>Le modèle a été entraîné sur le dataset ULB : il attend <code>Amount</code> et 28 composantes anonymisées <code>V1..V28</code>.
Une transaction bancaire de la plateforme (virement, retrait, dépôt) n'a pas ces composantes. Le module
<code>feature_bridge.py</code> applique une règle transparente :</p>
<ul><li><b>ulb-replay</b> : si le montant correspond exactement à une ligne ULB réservée (1 611 lignes rejouables), on rejoue ses vraies composantes. Le simulateur, les tests de bout en bout et les tests de charge utilisent ces montants.</li>
<li><b>neutral</b> : sinon, composantes à 0 (moyenne des composantes PCA centrées).</li></ul>
<p>Chaque réponse indique la source (<code>featureSource</code>) : rien n'est caché. Résultat mesuré : sur 12 lignes de fraude réelles rejouées, <b>9 sont bloquées ou envoyées en revue</b>.</p>
<h3>Décision et incertitude</h3>
<ul><li>Incertitude en ligne : <code>2 · min(p, 1 − p)</code> à partir de la probabilité calibrée.</li>
<li>Règle appliquée ensuite par risk-service : incertitude ≥ 0,30 → revue humaine ; p ≥ 0,85 → blocage ; p &lt; 0,20 → approbation ; sinon revue (zone grise).
<b>Une prédiction incertaine n'est jamais bloquée automatiquement.</b></li>
<li>Si ml-serving est lent ou en panne : délai de 500 ms, une reprise, disjoncteur (Resilience4j) → décision <code>REVIEW</code> (<code>ML_UNAVAILABLE</code>), jamais une approbation.</li></ul>
<h3>Durcissement</h3>
<ul><li>Schémas Pydantic stricts (nombres finis, bornes) ; <code>NaN</code> / <code>Infinity</code> refusés sans renvoyer l'entrée ; taille de requête limitée.</li>
<li>Le service refuse de démarrer sans jeton de service ; <code>/predict</code> et <code>/model/reload</code> ne sont jamais exposés par le gateway.</li>
<li>Image non-root (UID 10001), système de fichiers en lecture seule, image de base épinglée, <code>xgboost-cpu</code> (évite 1 Go de bibliothèques CUDA inutiles).</li></ul>

<h2>7. Déploiement</h2>
<table><tr><th>Environnement</th><th>MLflow</th><th>Pipeline</th><th>ml-serving</th></tr>
<tr><td>Docker Compose</td><td>service avec PostgreSQL, 1 Go</td><td>conteneur « one-shot » lancé au démarrage</td><td>service, chargé depuis le registre</td></tr>
<tr><td>Kubernetes (kind)</td><td>StatefulSet, limite 2 Gi, probes avec en-tête Host</td><td><b>Job</b> Kubernetes (<code>infra/k8s/jobs</code>)</td><td>Deployment, probes startup / liveness / readiness, HPA, PDB, NetworkPolicy (seuls risk-service, le gateway et le pipeline peuvent l'appeler)</td></tr>
<tr><td>CI (GitHub Actions)</td><td colspan="3">tests ML et MLOps, pip-audit, CodeQL Python, construction des images, scan Trivy, SBOM, signature cosign, déploiement de test sur kind avec le Job du pipeline et les tests de bout en bout</td></tr></table>
<p>Relancer le pipeline sur Kubernetes : <code>kubectl -n riskpulse delete job mlops-pipeline; kubectl apply -k infra/k8s/jobs</code>.</p>

<h2>8. Supervision du modèle</h2>
<table><tr><th>Métrique Prometheus</th><th>Usage</th></tr>
<tr><td><code>riskpulse_ml_inference_seconds</code></td><td>latence d'inférence (dashboard « ML inference »)</td></tr>
<tr><td><code>riskpulse_ml_prediction_uncertainty</code></td><td>distribution de l'incertitude ; alerte <code>HighMlUncertainty</code> si plus de 10 % des prédictions ont une incertitude ≥ 0,25 (dérive possible)</td></tr>
<tr><td><code>riskpulse_ml_predictions_total{{decision}}</code>, <code>riskpulse_ml_human_review_total</code></td><td>taux d'approbation, de revue et de blocage (dashboard « Model performance »)</td></tr>
<tr><td><code>riskpulse_ml_model_info{{version,source}}</code></td><td>version servie et source (registre ou bundle local)</td></tr>
<tr><td><code>riskpulse_ml_feature_source_total{{source}}</code></td><td>part des transactions rejouées vs neutres</td></tr>
<tr><td><code>fintech_risk_ml_fallback_total</code>, <code>fintech_risk_ml_call_seconds</code> (risk-service)</td><td>alerte <code>MlServingFallbackActive</code> quand les décisions passent par le repli</td></tr></table>

<h2>9. Tests et vérifications</h2>
<table><tr><th>Vérification</th><th>Résultat</th></tr>
<tr><td>Tests ml-serving (contrat, formats, validation, jeton, pont de features, métriques)</td><td class="ok">33 / 33, couverture 93 %</td></tr>
<tr><td>Tests du pipeline (logique des gates avec injection d'échec, entraînement synthétique, pipeline complet sur MLflow SQLite)</td><td class="ok">8 / 8</td></tr>
<tr><td>Tests de bout en bout sur Kubernetes (dont rejeu ULB, revue humaine, audit avec la version du modèle)</td><td class="ok">48 / 48</td></tr>
<tr><td>Job du pipeline sur Kubernetes</td><td class="ok">Completed : <code>riskpulse-fraud</code> enregistré, alias <code>champion</code>, ml-serving rechargé depuis le registre</td></tr>
<tr><td>Test de charge (6 898 transactions décidées par le modèle)</td><td class="ok">0,49 % d'erreurs au total, ml-serving monté à 2 réplicas par l'HPA</td></tr></table>

<h2>10. Problèmes rencontrés et solutions</h2>
<table><tr><th>Problème</th><th>Solution</th></tr>
<tr><td>Module autoencoder manquant au chargement du bundle ; erreur « input stream corrupted » de XGBoost</td><td>module restauré ; chargeur tolérant <code>bundle_io.py</code></td></tr>
<tr><td>Images de 2 Go à cause des roues CUDA (torch, xgboost)</td><td>torch CPU (index PyTorch) et <code>xgboost-cpu</code></td></tr>
<tr><td>MLflow + SQLAlchemy 2.1 bloqué par la politique Windows ; console cp1252 et emoji MLflow</td><td>SQLAlchemy 2.0.58 épinglé ; sortie forcée en UTF-8</td></tr>
<tr><td>Valeurs <code>NaN</code> : plantage du gestionnaire d'erreur 422</td><td>gestionnaire dédié qui ne renvoie pas l'entrée</td></tr>
<tr><td>MLflow : pilote PostgreSQL absent ; tué par manque de mémoire ; probes trop strictes au démarrage</td><td><code>postgresql+psycopg2://</code> ; 1 Go (Compose) puis 2 Gi (Kubernetes) ; délais de probes à 5 s</td></tr>
<tr><td>Le modèle ULB ne connaît pas les champs bancaires du contrat de l'équipe</td><td>format du contrat accepté par <code>/predict</code> + pont de features documenté</td></tr>
<tr><td>Fichier des lignes réservées absent de l'image (toutes les transactions en « neutral »)</td><td>ajouté à l'image ; vérifié par les tests de bout en bout (9/12 fraudes détectées)</td></tr></table>

<h2>11. Limites et suites possibles</h2>
<ul><li>Réentraîner un modèle sur les vraies variables bancaires de la plateforme (montant, heure, ancienneté du compte, solde…) au lieu du dataset ULB.</li>
<li>Déploiement progressif : servir le <code>challenger</code> en mode « shadow » (sans effet) avant promotion.</li>
<li>Suivi de dérive des données (Evidently) et réentraînement planifié déclenché par l'alerte d'incertitude.</li></ul>

<h2>12. Commandes utiles</h2>
<pre>python mlops/pipeline/run_pipeline.py --mode import          # pipeline complet (MLFLOW_TRACKING_URI défini)
cd mlops/serving &amp;&amp; python -m pytest                          # 33 tests ml-serving
cd mlops/pipeline &amp;&amp; python -m pytest                         # 8 tests pipeline
kubectl -n riskpulse delete job mlops-pipeline; kubectl apply -k infra/k8s/jobs   # relancer sur Kubernetes</pre>
</body></html>"""


def main() -> None:
    PDF.parent.mkdir(parents=True, exist_ok=True)
    with tempfile.TemporaryDirectory() as tmp:
        page = Path(tmp) / "mlops.html"
        page.write_text(html(), encoding="utf-8")
        edge = next(p for p in (r"C:\Program Files (x86)\Microsoft\Edge\Application\msedge.exe",
                                r"C:\Program Files\Microsoft\Edge\Application\msedge.exe") if Path(p).exists())
        subprocess.run([edge, "--headless=new", "--disable-gpu", "--no-pdf-header-footer",
                        f"--print-to-pdf={PDF}", page.as_uri()], check=True, timeout=180)
    print(f"wrote {PDF} ({PDF.stat().st_size // 1024} KiB)")


if __name__ == "__main__":
    main()
