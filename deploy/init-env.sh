#!/usr/bin/env bash
# Creates deploy/.env from the template with generated secrets. Never overwrites an existing one, prints no value.
set -euo pipefail
cd "$(dirname "$0")"
if [[ -e .env ]]; then echo ".env exists already; nothing changed."; exit 1; fi
umask 077
word() { openssl rand -hex 24; }
sed -e "s|^DB_PASSWORD=.*|DB_PASSWORD=$(word)|" \
    -e "s|^DB_ROOT_PASSWORD=.*|DB_ROOT_PASSWORD=$(word)|" \
    -e "s|^REDIS_PASSWORD=.*|REDIS_PASSWORD=$(word)|" \
    -e "s|^GRAFANA_PASSWORD=.*|GRAFANA_PASSWORD=$(word)|" \
    -e "s|^OTP_SECRET=.*|OTP_SECRET=$(word)|" \
    -e "s|^JWT_SECRET=.*|JWT_SECRET=$(openssl rand -base64 64 | tr -d '\n')|" .env.example > .env
echo "deploy/.env created. Still to fill in: SITE_HOST, MAIL_USERNAME, MAIL_PASSWORD."
