FROM gradle:8.12-jdk21 AS builder
WORKDIR /src
COPY backend ./backend
RUN gradle -p backend installDist --no-daemon

FROM eclipse-temurin:21-jre-alpine
RUN apk add --no-cache su-exec ffmpeg
RUN addgroup -S telefam && adduser -S telefam -G telefam
WORKDIR /app
COPY --from=builder /src/backend/build/install/telefam-auth-backend /app
COPY docker-entrypoint.sh /usr/local/bin/telefam-entrypoint
RUN chmod 0755 /usr/local/bin/telefam-entrypoint \
    && mkdir -p /var/lib/telefam/avatars \
    && chown -R telefam:telefam /var/lib/telefam
EXPOSE 8080
ENTRYPOINT ["/usr/local/bin/telefam-entrypoint"]
