# ---------- Etape 1 : construire le jar avec Maven ----------
FROM maven:3.9-eclipse-temurin-17 AS build
WORKDIR /app

# On copie d'abord le pom.xml seul : Docker garde les dependances en cache
# et ne les retelecharge pas tant que le pom.xml ne change pas.
COPY pom.xml .
RUN mvn -q -B dependency:go-offline

COPY src ./src
RUN mvn -q -B package -DskipTests

# ---------- Etape 2 : image finale legere (Java seulement, pas Maven) ----------
FROM eclipse-temurin:17-jre
WORKDIR /app
COPY --from=build /app/target/*.jar app.jar

# Memoire de la JVM (meme convention que l'equipe) ; modifiable avec -e JAVA_OPTS=...
ENV JAVA_OPTS="-Xms128m -Xmx256m"

EXPOSE 8083
# exec : Java reçoit le signal d'arrêt, finit ses requêtes et se retire d'Eureka
ENTRYPOINT ["sh", "-c", "exec java $JAVA_OPTS -jar app.jar"]
