#!/usr/bin/env bash
# Runs the catalog tests against a throwaway PostgreSQL and PostgREST.
# Needs PostgreSQL 15+ server binaries, a PostgREST binary and Node 22+.
#   POSTGREST=/path/to/postgrest ./run.sh
set -euo pipefail
here=$(cd "$(dirname "$0")" && pwd)
bin=${PG_BIN:-/usr/lib/postgresql/16/bin}
postgrest=${POSTGREST:-postgrest}
work=$(mktemp -d)
as_db() { if [ "$(id -u)" = 0 ]; then runuser -u postgres -- "$@"; else "$@"; fi; }
[ "$(id -u)" = 0 ] && chown postgres "$work"
cleanup() {
  [ -n "${api:-}" ] && kill "$api" 2>/dev/null || true
  as_db "$bin/pg_ctl" -D "$work/data" -m immediate stop >/dev/null 2>&1 || true
  rm -rf "$work"
}
trap cleanup EXIT

as_db "$bin/initdb" -D "$work/data" -U postgres -A trust >/dev/null
as_db "$bin/pg_ctl" -D "$work/data" -o "-p 54329 -k $work -c listen_addresses=localhost" -l "$work/pg.log" -w start >/dev/null
sql() { as_db "$bin/psql" -q -v ON_ERROR_STOP=1 -h localhost -p 54329 -U postgres -d postgres "$@"; }
sql < "$here/shim.sql"
for migration in "$here"/../migrations/*.sql; do sql < "$migration"; done

secret=local-test-secret-that-is-long-enough-1234
cat > "$work/postgrest.conf" <<CONF
db-uri = "postgres://authenticator:local@localhost:54329/postgres"
db-schemas = "public"
db-anon-role = "anon"
jwt-secret = "$secret"
server-port = 54330
CONF
"$postgrest" "$work/postgrest.conf" >"$work/postgrest.log" 2>&1 &
api=$!
for _ in $(seq 50); do curl -sf -o /dev/null http://localhost:54330/ && break; sleep 0.2; done

JWT_SECRET=$secret POSTGREST_URL=http://localhost:54330 \
  PSQL="$bin/psql -q -tA -v ON_ERROR_STOP=1 -h localhost -p 54329 -U postgres -d postgres" \
  node --experimental-strip-types --test "$@" "$here"/*.test.mjs
