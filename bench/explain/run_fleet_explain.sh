#!/usr/bin/env bash
# EXPLAIN (ANALYZE, BUFFERS) of the fleet queries before/after the V11 indexes, on a separate
# database (b2b_explain) inside the compose Postgres, so dev data is never touched.
# Needs the compose Postgres running (docker compose up -d postgres).
# Usage: bench/explain/run_fleet_explain.sh            (100k vehicles x 30 days)
#        VEHICLES=20000 DAYS=10 bench/explain/run_fleet_explain.sh   (quick run)
set -euo pipefail
cd "$(dirname "$0")/../.."

PG=${PG_CONTAINER:-b2b-postgres}
USER_DB=${DB_USER:-b2b_portal}
OUT=bench/explain/out
mkdir -p "$OUT"
psql_x() { docker exec -i "$PG" psql -q -v ON_ERROR_STOP=1 -U "$USER_DB" "$@"; }

echo "[1/4] fresh database b2b_explain, migrations before V11 applied with psql (no data)"
psql_x -d postgres -c "DROP DATABASE IF EXISTS b2b_explain" -c "CREATE DATABASE b2b_explain"
# Not pg_dump: its restore runs with an empty search_path and breaks on the ltree
# comparison inside V1's trigger WHEN clauses. One transaction per file, like Flyway.
for f in $(ls src/main/resources/db/migration/V*__*.sql | sort -V); do
  v=$(basename "$f" | sed -E 's/^V([0-9]+)__.*/\1/')
  if [ "$v" -lt 11 ]; then psql_x --single-transaction -d b2b_explain < "$f" >/dev/null; fi
done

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
       /(using|Scan on) idx_[a-z0-9_]+/{match($0,/idx_[a-z0-9_]+/); n=substr($0,RSTART,RLENGTH); if(index(idx,n)==0) idx=idx" "n}
       END{print q" | "t" | "b" | "idx}' "$OUT/$f.txt"
done
echo "Full plans: $OUT/before.txt $OUT/after.txt"
