#!/usr/bin/env bash
# CI only: proves that a backup really restores. WIPES the deployment it runs on.
set -euo pipefail
cd "$(dirname "$0")"
[[ "${CI:-}" == true ]] || { echo "Runs in CI only: it deletes all data."; exit 1; }
sql() { docker compose exec -T mysql sh -c 'MYSQL_PWD="$MYSQL_ROOT_PASSWORD" exec mysql -uroot -N soulm_schema -e "$0"' "$1"; }
printf '%s\n' Ada Admin first.manager@soulm.test +905550000001 Ci-Manager-Pass1 | docker compose run --rm --no-deps -T backend --app.first-manager=true
docker compose exec -T backend sh -c 'echo photo > /app/uploads/restore-check.txt'
before="$(sql 'SELECT COUNT(*), MAX(email) FROM managers')"
bash backup.sh /tmp/soulm-backup
docker compose down -v
RESTORE_CONFIRMED=yes bash restore.sh /tmp/soulm-backup/soulm-*.sql.gz
[[ "$(sql 'SELECT COUNT(*), MAX(email) FROM managers')" == "$before" ]]
[[ "$(docker compose exec -T backend cat /app/uploads/restore-check.txt)" == photo ]]
bash smoke.sh
echo "The backup restored the account and the photo."
