#!/bin/sh
# D86: Mosquitto with per-tower passwords and no manual edits.
# The password file is the administrator's static file (bridge and legacy users) plus the lines
# the API returns for every tower that announced itself. Every 10 s the list is fetched again;
# when it changes, Mosquitto reloads it with SIGHUP (no restart, connected towers stay).
set -eu
static=/mosquitto/secrets/passwd
merged=/mosquitto/data/passwd
devices=/mosquitto/data/devices.passwd
api=${HYDROMATE_API_INTERNAL_URL:-http://api:8080}

fetch() {
    [ -n "${HYDROMATE_BRIDGE_TOKEN:-}" ] || return 1
    curl -fsS --max-time 5 -H "X-HydroMate-Bridge-Token: $HYDROMATE_BRIDGE_TOKEN" \
        "$api/api/internal/mqtt/passwd" -o "$devices.new" || return 1
    # Only "user:$7$..." lines; anything else is dropped.
    grep -E '^[A-Za-z0-9_-]{1,64}:\$7\$' "$devices.new" > "$devices.tmp" || true
    mv "$devices.tmp" "$devices"
    rm -f "$devices.new"
}

build() {
    # awk 1 adds a final newline if a file lacks it.
    { awk 1 "$static"; [ -f "$devices" ] && awk 1 "$devices"; } > "$merged.tmp"
    if cmp -s "$merged.tmp" "$merged"; then rm -f "$merged.tmp"; return 1; fi
    chmod 600 "$merged.tmp"
    mv "$merged.tmp" "$merged"
}

fetch || echo 'Sin lista de torres de la API todavia; arranca con el archivo estatico.'
build || true

/usr/local/bin/hydromate-mosquitto "$@" &
pid=$!
trap 'kill -TERM "$pid" 2>/dev/null; wait "$pid"; exit 0' TERM INT

while kill -0 "$pid" 2>/dev/null; do
    sleep 10 &
    wait $! || true
    if fetch && build; then
        echo 'Lista de torres actualizada; recargando contrasenas.'
        kill -HUP "$pid" 2>/dev/null || true
    fi
done
wait "$pid"
