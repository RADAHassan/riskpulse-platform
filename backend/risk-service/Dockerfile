# ---------- Étape 1 : construire le jar ----------
FROM maven:3.9-eclipse-temurin-17 AS build
WORKDIR /build

# POM parent + POM de TOUS les modules (Maven les exige pour charger le reactor)
COPY pom.xml .
COPY api-gateway/pom.xml api-gateway/pom.xml
COPY Authentification-Service/pom.xml Authentification-Service/pom.xml
COPY customer-service/pom.xml customer-service/pom.xml
COPY transaction-service/pom.xml transaction-service/pom.xml
COPY risk-service/pom.xml risk-service/pom.xml
COPY notification_service/pom.xml notification_service/pom.xml
COPY audit-service/pom.xml audit-service/pom.xml

# Seul le code du module à construire
COPY risk-service/src risk-service/src

# -pl : ce module seulement ; -am : avec le parent. Cache Maven gardé entre les builds.
RUN --mount=type=cache,target=/root/.m2 \
    mvn -B -pl risk-service -am clean package -DskipTests

# ---------- Étape 2 : exécuter ----------
FROM eclipse-temurin:17-jre
WORKDIR /app

RUN apt-get update \
 && apt-get install -y --no-install-recommends curl \
 && rm -rf /var/lib/apt/lists/* \
 && useradd --system --no-create-home appuser

# Ne pas lancer l'application en root (moindre privilège)
USER appuser

COPY --from=build /build/risk-service/target/risk-service-*.jar app.jar

EXPOSE 8084

# Forme « exec » : java reçoit SIGTERM, donc l'arrêt gracieux fonctionne (rolling update)
# MaxRAMPercentage : le tas s'adapte à la limite mémoire du conteneur
# ExitOnOutOfMemoryError : un pod en manque de mémoire redémarre au lieu de rester à moitié mort
ENTRYPOINT ["java", \
  "-XX:MaxRAMPercentage=75", \
  "-XX:+ExitOnOutOfMemoryError", \
  "-jar", "app.jar"]