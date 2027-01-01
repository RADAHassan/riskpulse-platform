# ---------- Étape 1 : construire le jar ----------
FROM maven:3.10.2-eclipse-temurin-27@sha256:f290c21ed5f807f94c4d9cb4bfd7d73fa2be3b3905ee508130352935eea0e23f AS build
WORKDIR /build

# POM parent + les POM de tous les modules : Maven a besoin que chaque
# <module> déclaré dans le parent existe, même avec -pl
COPY pom.xml .
COPY risk-service/pom.xml risk-service/pom.xml
COPY customer-service/pom.xml customer-service/pom.xml
COPY Authentification-Service/pom.xml Authentification-Service/pom.xml
COPY transaction-service/pom.xml transaction-service/pom.xml
COPY notification_service/pom.xml notification_service/pom.xml

# Seules les sources de CE module sont copiées
COPY notification_service/src notification_service/src

# -pl : ce module seulement ; -am : avec le parent dont il dépend
RUN --mount=type=cache,target=/root/.m2 \
    mvn -B -pl notification_service -am clean package -DskipTests

# ---------- Étape 2 : exécuter ----------
FROM eclipse-temurin:25-jre@sha256:daac5882d913911e9e6a8636545b89fa774963a97a2f18f57825d288246ff15a
WORKDIR /app

# curl pour le healthcheck du compose ; utilisateur non-root
RUN apt-get update \
 && apt-get install -y --no-install-recommends curl \
 && rm -rf /var/lib/apt/lists/* \
 && useradd --system --no-create-home --uid 10001 appuser

USER 10001

COPY --from=build /build/notification_service/target/notification-service-0.1.0-SNAPSHOT.jar app.jar

EXPOSE 8085
ENTRYPOINT ["java", "-XX:MaxRAMPercentage=75", "-jar", "app.jar"]