FROM maven:3.9.11-eclipse-temurin-21 AS build
WORKDIR /workspace
ARG APP_PATH=.
COPY pom.xml ./
COPY src ./src
COPY services ./services
RUN set -eu; \
    case "$APP_PATH" in .|services/catalog-service|services/gateway|services/discovery-server) ;; *) exit 1 ;; esac; \
    mvn -B -f "$APP_PATH/pom.xml" -DskipTests package; \
    set -- "$APP_PATH"/target/*.jar; \
    [ "$#" -eq 1 ]; \
    cp "$1" /app.jar

FROM eclipse-temurin:21-jre
ARG APP_PATH=.
RUN set -eu; \
    case "$APP_PATH" in .|services/catalog-service) packages="curl tesseract-ocr tesseract-ocr-eng";; *) packages="curl";; esac; \
    apt-get update && apt-get install -y --no-install-recommends $packages \
    && rm -rf /var/lib/apt/lists/*
WORKDIR /app
COPY --from=build --chown=10001:10001 /app.jar ./app.jar
USER 10001:10001
EXPOSE 8080 8081 8088 8761
HEALTHCHECK --interval=10s --timeout=3s --start-period=30s --retries=5 \
    CMD curl -fsS "http://127.0.0.1:${HEALTH_PORT:-8080}/actuator/health/readiness" >/dev/null || exit 1
ENTRYPOINT ["java", "-jar", "/app/app.jar"]
