# Build multi-étapes : compile avec Maven, exécute sur un JRE léger.
FROM maven:3.9.9-eclipse-temurin-17 AS build
WORKDIR /app
COPY pom.xml .
RUN mvn -q -B dependency:go-offline
COPY src ./src
RUN mvn -q -B package -DskipTests

FROM eclipse-temurin:17-jre
WORKDIR /app
COPY --from=build /app/target/*.jar app.jar
ENV JAVA_OPTS="-Xms128m -Xmx256m"
EXPOSE 8761
# exec : Java reçoit le signal d'arrêt, finit ses requêtes et se retire d'Eureka
ENTRYPOINT ["sh", "-c", "exec java $JAVA_OPTS -jar app.jar"]
