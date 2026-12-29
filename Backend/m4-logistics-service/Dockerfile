# Image du microservice M4 — Logistique & Fulfillment (logistique-service, port 8084).
# ---------- Etape 1 : construire le jar avec Maven (rien à compiler avant, comme les autres services) ----------
FROM maven:3.9-eclipse-temurin-17 AS build
WORKDIR /app
COPY pom.xml .
RUN mvn -q -B dependency:go-offline
COPY src ./src
RUN mvn -q -B package -DskipTests

# ---------- Etape 2 : image finale (JRE seulement) ----------
FROM eclipse-temurin:17-jre

WORKDIR /app

# Le service ne tourne pas en root dans le conteneur
RUN groupadd --system logistics && useradd --system --gid logistics --home /app logistics

COPY --from=build /app/target/m4-logistics-service-0.0.1-SNAPSHOT.jar app.jar

ENV JAVA_OPTS="-Xms128m -Xmx256m"

USER logistics
EXPOSE 8084
HEALTHCHECK --interval=10s --timeout=5s --start-period=60s --retries=10 \
    CMD curl -fsS http://localhost:8084/actuator/health || exit 1
ENTRYPOINT ["sh", "-c", "exec java $JAVA_OPTS -jar /app/app.jar"]
