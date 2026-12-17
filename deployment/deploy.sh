#!/bin/sh
# Invoked by the existing main deployment executor, on the VPS only.
set -eu
taskRepoRoot=$(CDPATH= cd -- "$(dirname -- "$0")/.." && pwd)
. "$taskRepoRoot/deployment/require-rootless.sh"
taskEnvFile=${1:-/etc/hydromate/.env}
taskMqtt=${2:-}
taskPublic=${3:-}
# The VPS timer (/usr/local/bin/hydromate-auto-deploy, root-owned) passes only the env file.
# Without flags, take them from HYDROMATE_DEPLOY_FLAGS in that file, e.g. "--mqtt --public".
if [ $# -le 1 ] && [ -f "$taskEnvFile" ]; then
    taskFlags=$(sed -n 's/^HYDROMATE_DEPLOY_FLAGS=//p' "$taskEnvFile" | tail -n 1 | tr -d '"'"'")
    case " $taskFlags " in *' --mqtt '*) taskMqtt=--mqtt ;; esac
    case " $taskFlags " in *' --public '*) taskPublic=--public ;; esac
    unset taskFlags
fi
case "$taskMqtt" in
    ''|--mqtt) ;;
    *) echo 'Usage: sh deployment/deploy.sh /etc/hydromate/.env [--mqtt] [--public]' >&2; exit 1 ;;
esac
case "$taskPublic" in
    ''|--public) ;;
    *) echo 'Third argument must be --public or empty.' >&2; exit 1 ;;
esac
if [ ! -f "$taskEnvFile" ]; then
    echo 'Administrator must provision the private HydroMate environment file.' >&2
    exit 1
fi
compose() {
    docker compose -p hydromate -f "$taskRepoRoot/compose.production.yml" --env-file "$taskEnvFile" "$@"
}
compose config --quiet
# GET /api/version reports this commit; the automatic update waits for it.
HYDROMATE_GIT_SHA=$(git -C "$taskRepoRoot" rev-parse HEAD 2>/dev/null || echo desconocido)
export HYDROMATE_GIT_SHA
compose build --pull api
compose up -d --wait --wait-timeout 180 db api
# Never migrate in image build or concurrent container startup.
compose exec -T api php artisan migrate --force --no-interaction
compose exec -T api php /usr/local/bin/hydromate-healthcheck.php
# D87: scheduler after the migration (it reads the new tables). No healthcheck, so no --wait.
compose up -d scheduler || echo 'Aviso: el scheduler no arrancó; las alertas de desconexión se revisan al abrir Alertas.' >&2
# Public proxy before MQTT, so a broker problem never leaves the app without its routes.
if [ "$taskPublic" = --public ]; then
    compose exec -T api php -r '$u=parse_url(getenv("APP_URL")); if (!$u || ($u["scheme"] ?? "") !== "https" || empty($u["host"]) || ($u["port"] ?? 443) !== 9443 || !empty($u["path"]) || isset($u["user"]) || isset($u["query"]) || isset($u["fragment"])) { fwrite(STDERR, "Set HYDROMATE_APP_URL to an HTTPS base on port 9443, without /api or credentials.\n"); exit(1); }'
    # Recreate: git replaces default.conf with a new file, and a running container keeps
    # the old bind-mounted copy, so new routes (login, commands) would stay 404.
    compose --profile public up -d --force-recreate --wait --wait-timeout 180 https
fi
if [ "$taskMqtt" = --mqtt ]; then
    compose --profile mqtt build --pull mosquitto bridge
    compose --profile mqtt up -d --wait --wait-timeout 180 mosquitto bridge
fi
compose ps
