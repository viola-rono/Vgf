FROM gradle:8.12-jdk21 AS builder
WORKDIR /app
COPY build.gradle.kts settings.gradle.kts ./
COPY src ./src
RUN gradle installDist --no-daemon

FROM eclipse-temurin:21-jre-alpine
RUN apk add --no-cache ffmpeg \
    && addgroup -S telefam \
    && adduser -S telefam -G telefam
WORKDIR /app
COPY --from=builder /app/build/install/telefam-auth-backend /app
USER telefam
EXPOSE 8080
ENTRYPOINT ["/app/bin/telefam-auth-backend"]
