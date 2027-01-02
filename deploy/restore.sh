#!/usr/bin/env bash
# Puts a backup back: bash deploy/restore.sh <backup>.sql.gz
# Expects <backup>.uploads.tar.gz next to it. REPLACES the current database and photos.
set -euo pipefail
dump="${1:?usage: restore.sh <backup>.sql.gz}"
photos="${dump%.sql.gz}.uploads.tar.gz"
dump="$(realpath "$dump")"; photos="$(realpath "$photos")"
gzip -t "$dump" "$photos"
cd "$(dirname "$0")"
if [[ "${RESTORE_CONFIRMED:-}" != yes ]]; then
  read -r -p "This replaces the current database and photos. Type 'restore' to go on: " answer
  [[ "$answer" == restore ]] || { echo "Nothing changed."; exit 1; }
fi
docker compose up -d --wait mysql
docker compose stop web backend
docker compose exec -T mysql sh -c 'MYSQL_PWD="$MYSQL_ROOT_PASSWORD" exec mysql -uroot -e "DROP DATABASE IF EXISTS soulm_schema; CREATE DATABASE soulm_schema"'
gzip -dc "$dump" | docker compose exec -T mysql sh -c 'MYSQL_PWD="$MYSQL_ROOT_PASSWORD" exec mysql -uroot soulm_schema'
docker compose run --rm --no-deps -T --entrypoint sh backend -c 'find /app/uploads -mindepth 1 -delete && tar -C /app/uploads -xzf -' < "$photos"
docker compose up -d --wait
echo "Restored $(basename "$dump")."
