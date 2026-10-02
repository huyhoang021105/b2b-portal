#!/usr/bin/env bash
# Week 3 EXPLAIN (ANALYZE, BUFFERS): the snapshot job's event read before/after the V18 indexes, and
# one-day reads of rpt.vehicle_daily_snapshot before/after partitioning (V17). Runs in a separate
# database (b2b_explain_w3) inside the compose Postgres, so dev data is never touched.
# Needs only the Postgres container: docker compose up -d postgres (no app image build).
# Usage: bench/explain/run_w3_explain.sh                          (100k vehicles x 30 days)
#        VEHICLES=20000 DAYS=10 bench/explain/run_w3_explain.sh   (quick run)
set -euo pipefail
cd "$(dirname "$0")/../.."

PG=${PG_CONTAINER:-b2b-postgres}
USER_DB=${DB_USER:-b2b_portal}
DB=b2b_explain_w3
OUT=bench/explain/out
mkdir -p "$OUT"
psql_x() { docker exec -i "$PG" psql -q -v ON_ERROR_STOP=1 -U "$USER_DB" "$@"; }

echo "[1/5] fresh database $DB, migrations V1..V16 without the mock seeds (V13, V15)"
psql_x -d postgres -c "DROP DATABASE IF EXISTS $DB" -c "CREATE DATABASE $DB"
# One transaction per file, like Flyway (see run_fleet_explain.sh for why not pg_dump).
for f in $(ls src/main/resources/db/migration/V*__*.sql | sort -V); do
  v=$(basename "$f" | sed -E 's/^V([0-9]+)__.*/\1/')
  # V13/V15 seed the small mock tree and users; the volume seed below builds its own 221-node tree.
  if [ "$v" -lt 17 ] && [ "$v" -ne 13 ] && [ "$v" -ne 15 ]; then
    psql_x --single-transaction -d "$DB" < "$f" >/dev/null
  fi
done

echo "[2/5] seeding snapshots: ${VEHICLES:-100000} vehicles x ${DAYS:-30} days"
psql_x -d "$DB" -v vehicles="${VEHICLES:-100000}" -v days="${DAYS:-30}" < bench/explain/fleet_seed_volume.sql

echo "[3/5] seeding ops.ingest_event in time order (takes a few minutes)"
psql_x -d "$DB" -v vehicles="${VEHICLES:-100000}" -v days="${DAYS:-30}" < bench/explain/w3_seed_events.sql

echo "[4/5] EXPLAIN before V17/V18"
psql_x -d "$DB" < bench/explain/w3_queries.sql > "$OUT/w3-before.txt"

echo "[5/5] apply V17 (partition) + V18 (ingest_event indexes), ANALYZE, EXPLAIN after"
for v in 17 18; do
  psql_x --single-transaction -d "$DB" < "$(ls src/main/resources/db/migration/V${v}__*.sql)"
done
# VACUUM too, not only ANALYZE: the seed VACUUMed the "before" tables, and the rows V17 copied into the
# partitions have no visibility map yet. Without it the "after" plans pay hint-bit writes and cannot
# use index-only scans, which made the partitioned reads look slower than they are.
psql_x -d "$DB" -c "SET max_parallel_maintenance_workers = 0" \
  -c "VACUUM ANALYZE rpt.vehicle_daily_snapshot" -c "VACUUM ANALYZE ops.ingest_event"
psql_x -d "$DB" < bench/explain/w3_queries.sql > "$OUT/w3-after.txt"

# Per query: execution time, top-level buffers, indexes used, and how many snapshot partitions were scanned.
for f in w3-before w3-after; do
  echo "== $f"
  awk '/^### /{if(q)print q" | "t" | "b" | "idx" | partitions:"p; q=$2; t=""; b=""; idx=""; p=0; next}
       /Execution Time/{t=$3" ms"}
       /Buffers:/ && b==""{sub(/^ */,""); b=$0}
       /(using|Scan on) (idx_|vehicle_daily_snapshot_y)[a-z0-9_]+/{
           if (match($0,/idx_[a-z0-9_]+/)) { n=substr($0,RSTART,RLENGTH); if(index(idx,n)==0) idx=idx" "n }
       }
       /on vehicle_daily_snapshot_(y[0-9]+m[0-9]+|default)/{p++}
       /^ occurred_at /{print "correlation: "$0}
       END{print q" | "t" | "b" | "idx" | partitions:"p}' "$OUT/$f.txt"
done
echo "Full plans: $OUT/w3-before.txt $OUT/w3-after.txt"
