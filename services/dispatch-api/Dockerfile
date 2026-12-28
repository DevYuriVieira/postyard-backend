FROM maven:3.9.12-eclipse-temurin-21-alpine AS builder
WORKDIR /workspace

COPY pom.xml .
RUN mvn -B -q dependency:go-offline

COPY src ./src
RUN mvn -B -q package -DskipTests

FROM eclipse-temurin:21-jre-alpine AS runtime
WORKDIR /app

RUN apk upgrade --no-cache \
    && addgroup -g 1001 -S postyard \
    && adduser -u 1001 -S -G postyard -H -s /sbin/nologin postyard
COPY --from=builder --chown=1001:1001 /workspace/target/dispatch-api-*.jar /app/app.jar

USER 1001:1001
EXPOSE 8080

ENTRYPOINT ["java", "-XX:MaxRAMPercentage=75.0", "-Djava.io.tmpdir=/tmp", "-jar", "/app/app.jar"]
