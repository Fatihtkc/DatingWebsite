#!/usr/bin/env bash
# Backs up the database and the photos: bash deploy/backup.sh <target directory>
# Keeps the last 14 backups there. Copy them to another machine: a backup on the same disk does not survive the disk.
# Restoring: deploy/README.md.
set -euo pipefail
target="${1:?usage: backup.sh <target directory>}"
cd "$(dirname "$0")"
umask 077
stamp="$(date +%Y%m%d-%H%M%S)"
mkdir -p "$target"
# --hex-blob: the POINT column is binary. The password stays inside the container.
docker compose exec -T mysql sh -c 'MYSQL_PWD="$MYSQL_ROOT_PASSWORD" exec mysqldump -uroot --single-transaction --hex-blob --no-tablespaces --routines soulm_schema' \
  | gzip > "$target/soulm-$stamp.sql.gz.part"
docker compose exec -T backend sh -c 'tar -C /app/uploads -czf - .' > "$target/soulm-$stamp.uploads.tar.gz.part"
gzip -t "$target/soulm-$stamp.sql.gz.part" "$target/soulm-$stamp.uploads.tar.gz.part"
mv "$target/soulm-$stamp.sql.gz.part" "$target/soulm-$stamp.sql.gz"
mv "$target/soulm-$stamp.uploads.tar.gz.part" "$target/soulm-$stamp.uploads.tar.gz"
for kind in sql.gz uploads.tar.gz; do
  ls -1t "$target"/soulm-*."$kind" | tail -n +15 | xargs -r rm --
done
echo "Backup $stamp written to $target"
