# Script de présentation — 5 minutes

Discours à dire à voix haute, peu technique. Les actions à l'écran sont en *italique*.
Préparation : stack démarrée (`scripts/k8s-up.ps1 -Monitoring -Security` ou `scripts/dev-up.ps1`), onglets ouverts :
application (connecté en client dans une fenêtre, en analyste dans une autre), Grafana « Security posture »,
GitHub Actions (un run terminé), un terminal `kubectl`.

---

### 0:00 – 0:40 · Le problème et la solution

« Bonjour. RiskPulse est une plateforme bancaire qui détecte la fraude en temps réel.
Chaque virement, dépôt ou retrait est évalué par un modèle d'intelligence artificielle, validé statistiquement.
Notre principe clé : **quand le modèle n'est pas sûr, ce n'est jamais lui qui décide**.
La transaction part chez un analyste humain. Une transaction douteuse n'est jamais bloquée automatiquement,
et si le modèle tombe en panne, rien n'est approuvé à l'aveugle : tout passe en revue humaine. »

*Montrer le schéma d'architecture du README.*

### 0:40 – 1:40 · L'application en action

« Je suis ici un client. J'ai mon profil et mon compte. Je lance le simulateur : il envoie des opérations
tirées de vraies données bancaires anonymisées. »

*Page « My accounts » → Run simulator (20). Les statuts s'affichent : APPROVED, UNDER REVIEW, BLOCKED.*

« La plupart passent. Certaines sont bloquées, d'autres partent en revue.
Côté analyste, voici la file de revue : pour chaque cas, on voit la probabilité de fraude, le niveau
d'incertitude du modèle et la version du modèle qui a décidé. L'analyste tranche, avec un commentaire obligatoire. »

*Fenêtre analyste → Review queue → saisir un commentaire → Block.*

### 1:40 – 2:20 · L'équipe et la fiabilité

« Le projet a été mené par cinq personnes : le back-end en microservices, l'équipe ML pour le modèle,
l'équipe MLOps pour l'entraînement et la mise en production du modèle, le front-end, et moi pour l'infrastructure
et la sécurité. Mon rôle a été de coordonner l'intégration et de garantir que tout soit livré de façon sûre.
La plateforme tourne sur Kubernetes : elle ajoute des instances quand la charge monte, et si un composant tombe,
il est remplacé automatiquement. Nous l'avons mesuré par des tests de charge et de panne. »

*Grafana « Load & scalability » ou `kubectl get pods,hpa`.*

### 2:20 – 4:00 · DevSecOps : la sécurité intégrée à chaque étape (le cœur de ma partie)

« Notre approche s'appelle DevSecOps : la sécurité n'est pas vérifiée à la fin, elle est automatique, à chaque
modification du code. Concrètement, quatre niveaux de protection.

**Un — avant la fusion du code.** À chaque modification, la chaîne d'intégration analyse le code, cherche des
mots de passe oubliés, vérifie les bibliothèques vulnérables et les images des conteneurs. Si un problème grave est
trouvé, la modification est **bloquée** : elle ne peut pas partir en production. »

*GitHub Actions : le tableau récapitulatif des contrôles, ou une pull request bloquée.*

« **Deux — à la livraison.** Chaque image est signée numériquement et accompagnée de la liste de ses composants.
On sait exactement ce qui tourne et d'où ça vient.

**Trois — dans le cluster.** Un gardien, Kyverno, refuse tout ce qui n'est pas conforme : une image non signée,
un conteneur qui tourne en administrateur, un service sans limites. »

*Terminal : la commande refusée avec son message (voir `docs/security/evidence/kyverno-denied.md`).*

« **Quatre — en exploitation, avec un SIEM et un SOAR.** Le SIEM, c'est notre tour de contrôle de la sécurité :
il centralise les signaux — tentatives de connexion échouées, accès refusés, abus, vulnérabilités détectées
en continu — et déclenche des alertes. Le SOAR, c'est la réponse automatique : dès qu'une alerte de sécurité se
déclenche, un scénario automatique l'enregistre comme incident dans le journal d'audit, que personne ne peut modifier.
Rien ne se perd, et l'administrateur voit l'incident à côté des décisions métier. »

*Grafana « Security posture », puis la page Audit (événement SECURITY_INCIDENT).*

### 4:00 – 4:40 · Supervision et traçabilité

« Dix tableaux de bord suivent la santé du système, la performance du modèle et la sécurité.
Les seuils d'alerte suivent le cahier des charges : processeur au-dessus de 80 %, réponses de plus de 2 secondes,
plus de 5 % d'erreurs, service arrêté. Et chaque décision, du modèle comme de l'analyste, est tracée dans l'audit. »

### 4:40 – 5:00 · Conclusion

« Pour conclure : RiskPulse détecte la fraude avec un modèle validé, laisse l'humain décider quand le doute existe,
tient la charge et se répare seul, et la sécurité est vérifiée automatiquement du code jusqu'à la production.
Merci, je suis disponible pour vos questions. »

---

**Questions probables, réponses courtes**

- *« Que se passe-t-il si le modèle tombe ? »* — Tout passe en revue humaine, rien n'est approuvé automatiquement ; une alerte part.
- *« Comment savez-vous qu'une image n'a pas été modifiée ? »* — Elle est signée à la construction ; le cluster vérifie la signature avant de la lancer.
- *« SIEM / SOAR, c'est un produit du commerce ? »* — Non, une version légère construite avec nos outils : Prometheus et Grafana pour la collecte et les alertes, un petit automate de réponse qui écrit l'incident dans l'audit. Un produit complet (Wazuh, Splunk…) est une évolution possible.

Liste des captures d'écran : [`docs/screenshots/README.md`](screenshots/README.md).
