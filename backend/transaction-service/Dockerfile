# ---------- Étape 1 : construire le jar ----------
FROM maven:3.9-eclipse-temurin-17 AS build
WORKDIR /build

# POM parent + tous les pom.xml déclarés dans le réacteur Maven
COPY pom.xml .
COPY api-gateway/pom.xml api-gateway/pom.xml
COPY Authentification-Service/pom.xml Authentification-Service/pom.xml
COPY customer-service/pom.xml customer-service/pom.xml
COPY transaction-service/pom.xml transaction-service/pom.xml
COPY risk-service/pom.xml risk-service/pom.xml
COPY notification_service/pom.xml notification_service/pom.xml
COPY audit-service/pom.xml audit-service/pom.xml

# Sources du module cible uniquement
COPY transaction-service/src transaction-service/src

RUN --mount=type=cache,target=/root/.m2 \
    mvn -B -pl transaction-service -am clean package -DskipTests

# ---------- Étape 2 : exécuter ----------
FROM eclipse-temurin:17-jre
WORKDIR /app

RUN apt-get update \
 && apt-get install -y --no-install-recommends curl \
 && rm -rf /var/lib/apt/lists/* \
 && useradd --system --no-create-home appuser

USER appuser

COPY --from=build /build/transaction-service/target/transaction-service-0.1.0-SNAPSHOT.jar app.jar

EXPOSE 8083
ENTRYPOINT ["java", "-XX:MaxRAMPercentage=75", "-jar", "app.jar"]