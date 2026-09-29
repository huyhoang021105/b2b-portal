#!/usr/bin/env bash
# EXPLAIN (ANALYZE, BUFFERS) of the fleet queries before/after the V11 indexes, on a separate
# database (b2b_explain) inside the compose Postgres, so dev data is never touched.
# Usage: bench/explain/run_fleet_explain.sh            (100k vehicles x 30 days)
#        VEHICLES=20000 DAYS=10 bench/explain/run_fleet_explain.sh   (quick run)
set -euo pipefail
cd "$(dirname "$0")/../.."

PG=${PG_CONTAINER:-b2b-postgres}
USER_DB=${DB_USER:-b2b_portal}
SRC_DB=${DB_NAME:-b2b_portal}
OUT=bench/explain/out
mkdir -p "$OUT"
psql_x() { docker exec -i "$PG" psql -q -v ON_ERROR_STOP=1 -U "$USER_DB" "$@"; }

echo "[1/4] fresh database b2b_explain with the schema of $SRC_DB (V1..V9, no data)"
psql_x -d postgres -c "DROP DATABASE IF EXISTS b2b_explain" -c "CREATE DATABASE b2b_explain"
docker exec "$PG" pg_dump -s -U "$USER_DB" "$SRC_DB" | psql_x -d b2b_explain >/dev/null
# If the dev DB already ran V11, remove its indexes so "before" really is before.
psql_x -d b2b_explain -c "DROP INDEX IF EXISTS rpt.idx_vehicle_daily_snapshot_date_path_gist, rpt.idx_fleet_daily_rollup_scope_date"

echo "[2/4] seeding ${VEHICLES:-100000} vehicles x ${DAYS:-30} days (takes a few minutes)"
psql_x -d b2b_explain -v vehicles="${VEHICLES:-100000}" -v days="${DAYS:-30}" < bench/explain/fleet_seed_volume.sql

echo "[3/4] EXPLAIN before V11"
psql_x -d b2b_explain < bench/explain/fleet_queries.sql > "$OUT/before.txt"

echo "[4/4] apply V11, EXPLAIN after"
psql_x -d b2b_explain < src/main/resources/db/migration/V11__rpt_fleet_rollup_indexes.sql
psql_x -d b2b_explain -c "ANALYZE rpt.vehicle_daily_snapshot" -c "ANALYZE rpt.fleet_daily_rollup"
psql_x -d b2b_explain < bench/explain/fleet_queries.sql > "$OUT/after.txt"

# Short summary: per query, execution time, top-level buffers and the indexes used.
for f in before after; do
  echo "== $f"
  awk '/^### /{if(q)print q" | "t" | "b" | "idx; q=$2; t=""; b=""; idx=""; next}
       /Execution Time/{t=$3" ms"}
       /Buffers:/ && b==""{sub(/^ */,""); b=$0}
       /using [a-z_]+/{match($0,/using [a-z_]+/); n=substr($0,RSTART+6,RLENGTH-6); if(index(idx,n)==0) idx=idx" "n}
       END{print q" | "t" | "b" | "idx}' "$OUT/$f.txt"
done
echo "Full plans: $OUT/before.txt $OUT/after.txt"
