# Multi-stage build for FlowSuite Spring Boot 4 / Java 25 backend
FROM maven:3.9-eclipse-temurin-25 AS build
WORKDIR /app
COPY pom.xml .
RUN mvn -B dependency:go-offline
COPY src ./src
RUN mvn -B package -DskipTests

FROM eclipse-temurin:25-jre-alpine
WORKDIR /app
RUN addgroup -S flowsuite && adduser -S flowsuite -G flowsuite
USER flowsuite:flowsuite
COPY --from=build /app/target/flowsuite-0.0.1-SNAPSHOT.jar app.jar
ENV SERVER_PORT=8080
EXPOSE 8080
ENTRYPOINT ["java", "-jar", "/app/app.jar"]
