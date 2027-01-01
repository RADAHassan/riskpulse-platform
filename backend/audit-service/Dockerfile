# ---------- Étape 1 : construire le jar ----------
FROM maven:3.9-eclipse-temurin-17@sha256:1a352420f7aba21f5ad08df31bab55f74c013fb491f1ae8ab1dd7ff9ed698584 AS build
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
FROM eclipse-temurin:17-jre@sha256:7b3f930567d8ba7b2abb76dda6a57a4ee8d626e561358e59913dd10a86284acf
WORKDIR /app

RUN apt-get update \
 && apt-get install -y --no-install-recommends curl \
 && rm -rf /var/lib/apt/lists/* \
 && useradd --system --no-create-home --uid 10001 appuser

USER 10001

COPY --from=build /build/audit-service/target/audit-service-*.jar app.jar

EXPOSE 8086
ENTRYPOINT ["java", "-XX:MaxRAMPercentage=75", "-XX:+ExitOnOutOfMemoryError", "-jar", "app.jar"]