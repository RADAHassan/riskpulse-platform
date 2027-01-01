# ---------- Étape 1 : construire le jar ----------
FROM maven:3.9-eclipse-temurin-17@sha256:1a352420f7aba21f5ad08df31bab55f74c013fb491f1ae8ab1dd7ff9ed698584 AS build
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
FROM eclipse-temurin:17-jre@sha256:7b3f930567d8ba7b2abb76dda6a57a4ee8d626e561358e59913dd10a86284acf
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