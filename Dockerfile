# syntax=docker/dockerfile:1
FROM eclipse-temurin:21-jdk-jammy AS builder
WORKDIR /app

COPY gradle gradle
COPY gradlew gradle.properties settings.gradle build.gradle ./
COPY src src

RUN --mount=type=cache,target=/root/.gradle \
    sed -i 's/\r$//' gradlew && chmod +x gradlew && ./gradlew test bootJar --no-daemon

FROM eclipse-temurin:21-jre-jammy
WORKDIR /app

RUN mkdir -p /app/logs
COPY --from=builder /app/build/libs/app.jar /app/app.jar

EXPOSE 8080
ENTRYPOINT ["java", "-jar", "/app/app.jar"]
