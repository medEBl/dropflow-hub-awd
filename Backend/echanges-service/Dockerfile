# M6 echanges-service. Two-stage build: Maven compiles the jar, a small JRE image runs it.
FROM maven:3.9-eclipse-temurin-17 AS build
WORKDIR /app
# pom.xml first, alone: Docker caches the dependencies until the pom changes
COPY pom.xml .
RUN mvn -q -B dependency:go-offline
COPY src ./src
RUN mvn -q -B package -DskipTests

FROM eclipse-temurin:17-jre
WORKDIR /app
COPY --from=build /app/target/*.jar app.jar
# JVM memory, same convention as the team; override with -e JAVA_OPTS=...
ENV JAVA_OPTS="-Xms128m -Xmx256m"
EXPOSE 8086
# exec : Java reçoit le signal d'arrêt, finit ses requêtes et se retire d'Eureka
ENTRYPOINT ["sh", "-c", "exec java $JAVA_OPTS -jar app.jar"]
