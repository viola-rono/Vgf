#!/bin/sh
set -eu

mkdir -p /var/lib/telefam/avatars/backgrounds
chown -R telefam:telefam /var/lib/telefam/avatars

exec su-exec telefam:telefam /app/bin/telefam-auth-backend
