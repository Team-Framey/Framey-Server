FROM eclipse-temurin:21-jdk-alpine@sha256:c07bb82e004a166b5d3d63b84ad70e2e822f228505e2e0c0b8dfdc2890d22f13 AS build
RUN apk add --no-cache bash
WORKDIR /app
COPY . .
RUN chmod +x ./gradlew
RUN --mount=type=cache,target=/root/.gradle,sharing=locked \
    bash .github/scripts/ci/gradle-with-retry.sh :framey-application:archive-service:bootJar

# Runtime Stage
FROM eclipse-temurin:21-jre-alpine@sha256:5d7689f47d670aca766b9503a70bccc2d73b4eb9221ae8f714ae958313c4ce70
WORKDIR /app
RUN addgroup -S -g 10001 framey && adduser -S -u 10001 -G framey framey \
    && mkdir -p /app/logs && chown -R framey:framey /app
COPY --chown=framey:framey --from=build \
    /app/framey-application/archive-service/build/libs/*.jar \
    app.jar
USER 10001:10001
EXPOSE 8083
ENTRYPOINT ["java", "-jar", "app.jar"]
