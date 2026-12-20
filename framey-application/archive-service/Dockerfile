FROM eclipse-temurin:25-jdk-alpine@sha256:22edbb1021420ae6e248519d1af07577742314d67d4c60fcbb2e285b7e47fa78 AS build
RUN apk add --no-cache bash
WORKDIR /app
COPY . .
RUN chmod +x ./gradlew
RUN --mount=type=cache,target=/root/.gradle,sharing=locked \
    bash .github/scripts/ci/gradle-with-retry.sh :framey-application:archive-service:bootJar

# Runtime Stage
FROM eclipse-temurin:25-jre-alpine@sha256:69c2a26e9894016e274c880fa542956d005b3755f84db765145185e87405bd89
WORKDIR /app
RUN addgroup -S -g 10001 framey && adduser -S -u 10001 -G framey framey \
    && mkdir -p /app/logs && chown -R framey:framey /app
COPY --chown=framey:framey --from=build \
    /app/framey-application/archive-service/build/libs/*.jar \
    app.jar
USER 10001:10001
EXPOSE 8083
ENTRYPOINT ["java", "-jar", "app.jar"]
