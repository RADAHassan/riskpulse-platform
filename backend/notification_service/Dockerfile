# ---------- Étape 1 : construire le jar ----------
FROM maven:3.9-eclipse-temurin-17 AS build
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
FROM eclipse-temurin:17-jre
WORKDIR /app

# curl pour le healthcheck du compose ; utilisateur non-root
RUN apt-get update \
 && apt-get install -y --no-install-recommends curl \
 && rm -rf /var/lib/apt/lists/* \
 && useradd --system --no-create-home appuser

USER appuser

COPY --from=build /build/notification_service/target/notification-service-0.1.0-SNAPSHOT.jar app.jar

EXPOSE 8085
ENTRYPOINT ["java", "-XX:MaxRAMPercentage=75", "-jar", "app.jar"]