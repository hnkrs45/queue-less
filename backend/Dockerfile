# syntax=docker/dockerfile:1
# Multi-stage Java 25 build for QueueLess backend (NOT RUN locally; verified in GitHub Actions / Render)

FROM eclipse-temurin:25-jdk AS build
WORKDIR /app

COPY .mvn/ .mvn/
COPY mvnw pom.xml ./
RUN chmod +x mvnw && ./mvnw -B dependency:go-offline

COPY src/ src/
RUN ./mvnw -B -DskipTests package

FROM eclipse-temurin:25-jre AS runtime
WORKDIR /app

# Create non-root user
RUN groupadd --system queueless && useradd --system --gid queueless --no-create-home queueless

COPY --from=build /app/target/*.jar app.jar
RUN chown queueless:queueless /app/app.jar

USER queueless

ENV PORT=8080
ENV JAVA_OPTS="-XX:MaxRAMPercentage=70.0 -XX:InitialRAMPercentage=25.0 -Djava.security.egd=file:/dev/./urandom"
EXPOSE 8080

ENTRYPOINT ["sh", "-c", "exec java $JAVA_OPTS -Dserver.port=${PORT} -jar /app/app.jar"]
