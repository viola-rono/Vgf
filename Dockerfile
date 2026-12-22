FROM gradle:8.12-jdk21 AS builder
WORKDIR /src
COPY backend ./backend
RUN gradle -p backend installDist --no-daemon

FROM eclipse-temurin:21-jre-alpine
RUN addgroup -S telefam && adduser -S telefam -G telefam
WORKDIR /app
COPY --from=builder /src/backend/build/install/telefam-auth-backend /app
RUN mkdir -p /var/lib/telefam/avatars && chown -R telefam:telefam /var/lib/telefam
USER telefam
EXPOSE 8080
ENTRYPOINT ["/app/bin/telefam-auth-backend"]
