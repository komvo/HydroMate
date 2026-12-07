#!/bin/sh
# HydroMate backup (D84): PostgreSQL + persistent bridge inbox, with counts and checksums.
#
#   sh deployment/backup.sh /etc/hydromate/.env /var/backups/hydromate
#
# Produces <dest>/<UTC stamp>/ with:
#   postgres.dump          pg_dump custom format (no owner/privileges; restore.sh assigns the app role)
#   postgres-counts.txt    rows per table and last migration, compared after a restore
#   bridge-inbox.sqlite    consistent copy of /state/inbox.sqlite (SQLite online backup API)
#   bridge-counts.txt      inbox rows per state
#   manifest.txt, SHA256SUMS
# Not included on purpose: secrets (.env, TLS keys, MQTT passwords) — kept by the administrator
# apart from backups — Mosquitto in-flight sessions and API logs/cache (rebuilt on start).
# Env: HYDROMATE_BACKUP_KEEP (default 14 backups), HYDROMATE_COMPOSE_PROJECT (default hydromate).
set -eu
umask 077
taskRepoRoot=$(CDPATH= cd -- "$(dirname -- "$0")/.." && pwd)
taskEnvFile=${1:-}
taskDest=${2:-}
if [ -z "$taskEnvFile" ] || [ -z "$taskDest" ]; then
    echo 'Usage: sh deployment/backup.sh /etc/hydromate/.env /var/backups/hydromate' >&2
    exit 1
fi
taskProject=${HYDROMATE_COMPOSE_PROJECT:-hydromate}
taskKeep=${HYDROMATE_BACKUP_KEEP:-14}
# Local drills may use another Docker daemon, never against the production project name.
if [ "${HYDROMATE_BACKUP_LOCAL_TEST:-0}" = 1 ]; then
    [ "$taskProject" != hydromate ] || { echo 'Local test mode cannot target the hydromate project.' >&2; exit 1; }
else
    . "$taskRepoRoot/deployment/require-rootless.sh"
fi
[ -f "$taskEnvFile" ] || { echo 'Missing private environment file.' >&2; exit 1; }
compose() {
    docker compose -p "$taskProject" -f "$taskRepoRoot/compose.production.yml" --env-file "$taskEnvFile" "$@"
}

taskStamp=$(date -u +%Y%m%dT%H%M%SZ)
taskDir="$taskDest/$taskStamp"
taskTmp="$taskDir.partial"
mkdir -p "$taskTmp"
trap 'rm -rf "$taskTmp"' EXIT

echo "BACKUP start project=$taskProject dir=$taskDir"
compose exec -T db pg_isready -U postgres >/dev/null

# 1. PostgreSQL: consistent snapshot of the whole database in one transaction.
compose exec -T db sh -c 'pg_dump -U postgres -d "$POSTGRES_DB" --format=custom --no-owner --no-privileges' \
    > "$taskTmp/postgres.dump"
# The archive must be readable by pg_restore before it counts as a backup.
compose exec -T db pg_restore --list < "$taskTmp/postgres.dump" > "$taskTmp/postgres-toc.txt"
taskCountSql="SELECT table_name || '|' || (xpath('/row/c/text()', query_to_xml(format('SELECT count(*) AS c FROM public.%I', table_name), false, true, '')))[1]::text FROM information_schema.tables WHERE table_schema = 'public' AND table_type = 'BASE TABLE' ORDER BY table_name"
compose exec -T db sh -c "psql -U postgres -d \"\$POSTGRES_DB\" -At -v ON_ERROR_STOP=1 -c \"$taskCountSql\"" \
    | tr -d '\r' > "$taskTmp/postgres-counts.txt"
taskMigration=$(compose exec -T db sh -c 'psql -U postgres -d "$POSTGRES_DB" -At -c "SELECT max(migration) FROM migrations"' | tr -d '\r')

# 2. Bridge inbox: online backup (safe while the bridge writes) plus integrity check.
taskBridgeScript='
import os, sqlite3, sys, tempfile
path = "/state/inbox.sqlite"
if not os.path.exists(path):
    sys.stderr.write("ABSENT\n"); sys.exit(3)
src = sqlite3.connect("file:" + path + "?mode=ro", uri=True)
fd, copy = tempfile.mkstemp(dir="/tmp"); os.close(fd)
dst = sqlite3.connect(copy); src.backup(dst)
if dst.execute("PRAGMA integrity_check").fetchone()[0] != "ok":
    sys.stderr.write("CORRUPT\n"); sys.exit(4)
for state, count in dst.execute("SELECT state, count(*) FROM inbox GROUP BY state ORDER BY state"):
    sys.stderr.write("%s|%d\n" % (state, count))
dst.close(); src.close()
with open(copy, "rb") as data: sys.stdout.buffer.write(data.read())
os.remove(copy)
'
taskBridge=absent
taskBridgeRunning=0
if compose --profile mqtt ps --status running --services 2>/dev/null | grep -qx bridge; then
    taskBridgeRunning=1
fi
# Without a running bridge, use its image only if it exists (never build or pull during a backup).
taskBridgeImage=$(compose --profile mqtt config --images 2>/dev/null | grep '^hydromate-bridge:' || true)
if [ "$taskBridgeRunning" = 1 ] || { [ -n "$taskBridgeImage" ] && docker image inspect "$taskBridgeImage" >/dev/null 2>&1; }; then
    set +e
    if [ "$taskBridgeRunning" = 1 ]; then
        compose --profile mqtt exec -T bridge python -c "$taskBridgeScript" > "$taskTmp/bridge-inbox.sqlite" 2> "$taskTmp/bridge-counts.txt"
    else
        compose --profile mqtt run --rm --no-deps -T --entrypoint python bridge -c "$taskBridgeScript" \
            > "$taskTmp/bridge-inbox.sqlite" 2> "$taskTmp/bridge-counts.txt"
    fi
    taskStatus=$?
    set -e
    case $taskStatus in
        0) taskBridge=included ;;
        3) taskBridge=absent; rm -f "$taskTmp/bridge-inbox.sqlite" ;;
        *) echo "Bridge inbox backup failed (status $taskStatus):" >&2; cat "$taskTmp/bridge-counts.txt" >&2; exit 1 ;;
    esac
    # docker compose run may add its own lines on stderr; keep only state|count lines.
    grep -E '^[a-z]+\|[0-9]+$' "$taskTmp/bridge-counts.txt" > "$taskTmp/bridge-counts.clean" || true
    mv "$taskTmp/bridge-counts.clean" "$taskTmp/bridge-counts.txt"
fi
[ "$taskBridge" = included ] || rm -f "$taskTmp/bridge-counts.txt"

# 3. Manifest and checksums.
taskCommit=$(git -C "$taskRepoRoot" rev-parse --short HEAD 2>/dev/null || echo unknown)
{
    echo "created_at=$taskStamp"
    echo "project=$taskProject"
    echo "git_commit=$taskCommit"
    echo "last_migration=$taskMigration"
    echo "bridge_inbox=$taskBridge"
    echo "excluded=secrets(.env,TLS,MQTT passwords),mosquitto sessions,api logs/cache"
} > "$taskTmp/manifest.txt"
(cd "$taskTmp" && sha256sum postgres.dump postgres-counts.txt manifest.txt \
    $( [ "$taskBridge" = included ] && echo bridge-inbox.sqlite bridge-counts.txt ) > SHA256SUMS)
rm -f "$taskTmp/postgres-toc.txt"
mv "$taskTmp" "$taskDir"
trap - EXIT

# 4. Retention: keep the newest $taskKeep complete backups.
taskTotal=$(find "$taskDest" -mindepth 1 -maxdepth 1 -type d -name '20*Z' | wc -l)
if [ "$taskTotal" -gt "$taskKeep" ]; then
    find "$taskDest" -mindepth 1 -maxdepth 1 -type d -name '20*Z' | sort | head -n "$((taskTotal - taskKeep))" |
        while IFS= read -r old; do rm -rf "$old"; echo "BACKUP pruned $old"; done
fi
echo "BACKUP ok dir=$taskDir migration=$taskMigration bridge_inbox=$taskBridge"
cat "$taskDir/postgres-counts.txt"
echo 'Copy this directory off the VPS (another host or disk); a backup on the same disk is not a backup.'
