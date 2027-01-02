#!/usr/bin/env bash
# Temporary: starts PostgreSQL, PostgREST and the review catalog in the background.
set -euo pipefail
PG_BIN=${PG_BIN:-/usr/lib/postgresql/16/bin}
POSTGREST=${POSTGREST:-postgrest}
work=/tmp/review-db
rm -rf "$work" && mkdir -p "$work/pg" /tmp/fixtures
as_db() { if [ "$(id -u)" = 0 ]; then runuser -u postgres -- "$@"; else sudo -u postgres "$@"; fi; }
if [ "$(id -u)" = 0 ]; then chown postgres "$work/pg"; else sudo chown postgres "$work/pg"; fi
as_db "$PG_BIN/initdb" -D "$work/pg/data" -U postgres -A trust >/dev/null
as_db "$PG_BIN/pg_ctl" -D "$work/pg/data" -o "-p 54329 -k $work/pg -c listen_addresses=localhost" -l "$work/pg/pg.log" -w start >/dev/null
sql() { "$PG_BIN/psql" -q -v ON_ERROR_STOP=1 -h localhost -p 54329 -U postgres -d postgres "$@"; }
sql < backend/supabase/tests/shim.sql
for migration in backend/supabase/migrations/*.sql; do sql < "$migration"; done
secret=local-review-secret-that-is-long-enough-1234
cat > "$work/postgrest.conf" <<CONF
db-uri = "postgres://authenticator:local@localhost:54329/postgres"
db-schemas = "public"
db-anon-role = "anon"
jwt-secret = "$secret"
server-port = 54330
CONF
nohup "$POSTGREST" "$work/postgrest.conf" >/tmp/postgrest.log 2>&1 &
for _ in $(seq 50); do curl -sf -o /dev/null http://localhost:54330/ && break; sleep 0.2; done
python3 .github/e2e-fixtures.py /tmp/fixtures
JWT_SECRET=$secret POSTGREST_URL=http://localhost:54330 FIXTURES=/tmp/fixtures PG_BIN=$PG_BIN \
  nohup node --experimental-strip-types .github/e2e-stack.mjs >/tmp/stack.log 2>&1 &
for _ in $(seq 100); do grep -q "review catalog ready" /tmp/stack.log 2>/dev/null && break; sleep 0.2; done
cat /tmp/stack.log
grep -q "review catalog ready" /tmp/stack.log
