# ---------- Étape 1 : construire le jar ----------
FROM maven:3.9-eclipse-temurin-17 AS build
WORKDIR /build

# Parent + pom de TOUS les modules déclarés (Maven vérifie leur existence)
COPY pom.xml .
COPY api-gateway/pom.xml                          api-gateway/pom.xml
COPY risk-service/pom.xml                         risk-service/pom.xml
COPY customer-service/pom.xml                     customer-service/pom.xml
COPY Authentification-Service/pom.xml             Authentification-Service/pom.xml
COPY transaction-service/pom.xml                  transaction-service/pom.xml
COPY notification_service/pom.xml                 notification_service/pom.xml
COPY audit-service/pom.xml                        audit-service/pom.xml

# Seul le code du module à construire
COPY audit-service/src audit-service/src

RUN --mount=type=cache,target=/root/.m2 \
    mvn -B -pl audit-service -am clean package -DskipTests

# ---------- Étape 2 : exécuter ----------
FROM eclipse-temurin:17-jre
WORKDIR /app

RUN apt-get update \
 && apt-get install -y --no-install-recommends curl \
 && rm -rf /var/lib/apt/lists/* \
 && useradd --system --no-create-home appuser

USER appuser

COPY --from=build /build/audit-service/target/audit-service-*.jar app.jar

EXPOSE 8086
ENTRYPOINT ["java", "-XX:MaxRAMPercentage=75", "-XX:+ExitOnOutOfMemoryError", "-jar", "app.jar"]