# Image du microservice M4 — Logistique & Fulfillment (logistique-service, port 8084).
# Le jar est construit AVANT par Maven (mvnw.cmd -DskipTests package, ou IntelliJ > Maven > package) :
# l'image n'a besoin que du JRE Java 17, déjà utilisé par le reste du projet.
FROM eclipse-temurin:17-jre

WORKDIR /app

# Le service ne tourne pas en root dans le conteneur
RUN groupadd --system logistics && useradd --system --gid logistics --home /app logistics

COPY target/m4-logistics-service-0.0.1-SNAPSHOT.jar app.jar

USER logistics
EXPOSE 8084
ENTRYPOINT ["java", "-jar", "/app/app.jar"]
