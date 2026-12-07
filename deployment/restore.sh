#!/bin/sh
# HydroMate restore (D84): replaces the database and the bridge inbox with a backup made by
# deployment/backup.sh, then verifies row counts against the backup before starting services.
#
#   sh deployment/restore.sh /etc/hydromate/.env /var/backups/hydromate/<stamp> --yes [--mqtt]
#
# Destructive: the current database is dropped. Make a fresh backup first if it holds anything
# worth keeping. Secrets (.env, TLS, MQTT passwords) must already be in place.
set -eu
umask 077
taskRepoRoot=$(CDPATH= cd -- "$(dirname -- "$0")/.." && pwd)
taskEnvFile=${1:-}
taskDir=${2:-}
taskConfirm=${3:-}
taskMqtt=${4:-}
if [ -z "$taskEnvFile" ] || [ -z "$taskDir" ] || [ "$taskConfirm" != --yes ]; then
    echo 'Usage: sh deployment/restore.sh /etc/hydromate/.env /var/backups/hydromate/<stamp> --yes [--mqtt]' >&2
    exit 1
fi
case "$taskMqtt" in ''|--mqtt) ;; *) echo 'Fourth argument must be --mqtt or empty.' >&2; exit 1 ;; esac
taskProject=${HYDROMATE_COMPOSE_PROJECT:-hydromate}
if [ "${HYDROMATE_BACKUP_LOCAL_TEST:-0}" = 1 ]; then
    [ "$taskProject" != hydromate ] || { echo 'Local test mode cannot target the hydromate project.' >&2; exit 1; }
else
    . "$taskRepoRoot/deployment/require-rootless.sh"
fi
[ -f "$taskEnvFile" ] || { echo 'Missing private environment file.' >&2; exit 1; }
[ -f "$taskDir/SHA256SUMS" ] && [ -f "$taskDir/postgres.dump" ] || { echo 'Not a HydroMate backup directory.' >&2; exit 1; }
compose() {
    docker compose -p "$taskProject" -f "$taskRepoRoot/compose.production.yml" --env-file "$taskEnvFile" "$@"
}

echo "RESTORE start project=$taskProject from=$taskDir"
# 1. Never restore a damaged or altered backup.
(cd "$taskDir" && sha256sum -c --quiet SHA256SUMS)
echo 'RESTORE checksums ok'
taskCountSql="SELECT table_name || '|' || (xpath('/row/c/text()', query_to_xml(format('SELECT count(*) AS c FROM public.%I', table_name), false, true, '')))[1]::text FROM information_schema.tables WHERE table_schema = 'public' AND table_type = 'BASE TABLE' ORDER BY table_name"

# 2. Stop writers. The ESP32 keeps its own queue (D81) and resends after the restore.
compose --profile mqtt --profile public stop https bridge api >/dev/null 2>&1 || true
compose up -d --wait --wait-timeout 180 db

# 3. Recreate the database owned by the application role and load the dump into it.
compose exec -T db sh -c '
set -eu
dropdb -U postgres --if-exists --force "$POSTGRES_DB"
createdb -U postgres -O "$HYDROMATE_DB_USERNAME" "$POSTGRES_DB"
psql -U postgres -d "$POSTGRES_DB" -v ON_ERROR_STOP=1 -qc "ALTER SCHEMA public OWNER TO \"$HYDROMATE_DB_USERNAME\""'
compose exec -T db sh -c 'pg_restore -U postgres -d "$POSTGRES_DB" --no-owner --role="$HYDROMATE_DB_USERNAME" --exit-on-error' \
    < "$taskDir/postgres.dump"
compose exec -T db sh -c "psql -U postgres -d \"\$POSTGRES_DB\" -At -v ON_ERROR_STOP=1 -c \"$taskCountSql\"" \
    | tr -d '\r' > "$taskDir.restored-counts.txt"
if ! diff -u "$taskDir/postgres-counts.txt" "$taskDir.restored-counts.txt"; then
    echo 'RESTORE FAILED: row counts differ from the backup. Services stay stopped.' >&2
    exit 1
fi
rm -f "$taskDir.restored-counts.txt"
echo 'RESTORE postgres ok (row counts match the backup)'

# 4. Bridge inbox: replaced atomically inside its volume, then checked.
if [ -f "$taskDir/bridge-inbox.sqlite" ]; then
    compose --profile mqtt run --rm --no-deps -T --entrypoint sh bridge -c \
        'cat > /state/inbox.sqlite.restore && mv /state/inbox.sqlite.restore /state/inbox.sqlite && rm -f /state/inbox.sqlite-journal' \
        < "$taskDir/bridge-inbox.sqlite"
    compose --profile mqtt run --rm --no-deps -T --entrypoint python bridge -c '
import sqlite3, sys
db = sqlite3.connect("/state/inbox.sqlite")
assert db.execute("PRAGMA integrity_check").fetchone()[0] == "ok"
for state, count in db.execute("SELECT state, count(*) FROM inbox GROUP BY state ORDER BY state"):
    print("%s|%d" % (state, count))' | tr -d '\r' | grep -E '^[a-z]+\|[0-9]+$' > "$taskDir.bridge-restored.txt" || true
    if ! diff -u "$taskDir/bridge-counts.txt" "$taskDir.bridge-restored.txt"; then
        echo 'RESTORE FAILED: bridge inbox differs from the backup.' >&2
        exit 1
    fi
    rm -f "$taskDir.bridge-restored.txt"
    echo 'RESTORE bridge inbox ok'
fi

# 5. Start again. migrate only applies migrations newer than the backup (never down).
compose up -d --wait --wait-timeout 180 api
compose exec -T api php artisan migrate --force --no-interaction
compose exec -T api sh -c 'php /usr/local/bin/hydromate-healthcheck.php'
if [ "$taskMqtt" = --mqtt ]; then
    compose --profile mqtt up -d --wait --wait-timeout 180 mosquitto bridge
fi
echo 'RESTORE ok. Start the public proxy with deploy.sh --public if it was running.'
