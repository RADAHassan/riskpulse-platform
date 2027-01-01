# ---------- Étape 1 : construire le jar ----------
FROM maven:3.10.2-eclipse-temurin-27@sha256:f290c21ed5f807f94c4d9cb4bfd7d73fa2be3b3905ee508130352935eea0e23f AS build
WORKDIR /build

# POM parent + poms de TOUS les modules déclarés dans le parent
COPY pom.xml .
COPY api-gateway/pom.xml api-gateway/pom.xml
COPY Authentification-Service/pom.xml Authentification-Service/pom.xml
COPY customer-service/pom.xml customer-service/pom.xml
COPY transaction-service/pom.xml transaction-service/pom.xml
COPY risk-service/pom.xml risk-service/pom.xml
COPY notification_service/pom.xml notification_service/pom.xml
COPY audit-service/pom.xml audit-service/pom.xml

# Seules les sources du module à construire
COPY Authentification-Service/src Authentification-Service/src

RUN --mount=type=cache,target=/root/.m2 \
    mvn -B -pl Authentification-Service -am clean package -DskipTests

# ---------- Étape 2 : exécuter ----------
FROM eclipse-temurin:25-jre@sha256:daac5882d913911e9e6a8636545b89fa774963a97a2f18f57825d288246ff15a
WORKDIR /app

RUN apt-get update \
 && apt-get install -y --no-install-recommends curl \
 && rm -rf /var/lib/apt/lists/* \
 && useradd --system --no-create-home --uid 10001 appuser

USER 10001

COPY --from=build /build/Authentification-Service/target/Authentification-Service-*.jar app.jar

EXPOSE 8081
ENTRYPOINT ["java", "-XX:MaxRAMPercentage=75", "-jar", "app.jar"]