#!/usr/bin/env bash
# EXPLAIN (ANALYZE, BUFFERS) for Track J2 before/after V16 on database b2b_explain_ops
set -euo pipefail
cd "$(dirname "$0")/../.."

PG=${PG_CONTAINER:-b2b-postgres}
USER_DB=${DB_USER:-b2b_portal}
OUT=bench/explain/out
mkdir -p "$OUT"
psql_x() { docker exec -i "$PG" psql -q -v ON_ERROR_STOP=1 -U "$USER_DB" "$@"; }

echo "[1/4] Setting up fresh database b2b_explain_ops with migrations V1..V15"
psql_x -d postgres -c "DROP DATABASE IF EXISTS b2b_explain_ops" -c "CREATE DATABASE b2b_explain_ops"
for f in $(ls src/main/resources/db/migration/V*__*.sql | sort -V); do
  v=$(basename "$f" | sed -E 's/^V([0-9]+)__.*/\1/')
  if [ "$v" -lt 16 ]; then psql_x --single-transaction -d b2b_explain_ops < "$f" >/dev/null; fi
done

echo "[2/4] Seeding ${REQUESTS:-100000} requests and ${CASES:-10000} error cases"
psql_x -d b2b_explain_ops -v requests="${REQUESTS:-100000}" -v cases="${CASES:-10000}" < bench/explain/ops_seed_volume.sql
psql_x -d b2b_explain_ops -c "ANALYZE ops.request_log" -c "ANALYZE ops.error_case"

echo "[3/4] Running EXPLAIN before V16"
psql_x -d b2b_explain_ops < bench/explain/ops_queries.sql > "$OUT/ops_before.txt"

echo "[4/4] Applying V16 and running EXPLAIN after"
psql_x -d b2b_explain_ops < src/main/resources/db/migration/V16__ops_partitioning_and_indexes.sql
psql_x -d b2b_explain_ops -c "ANALYZE ops.request_log" -c "ANALYZE ops.error_case" -c "ANALYZE rpt.request_hourly_rollup"
psql_x -d b2b_explain_ops < bench/explain/ops_queries.sql > "$OUT/ops_after.txt"

for f in ops_before ops_after; do
  echo "== $f =="
  awk '/^### /{if(q)print q" | "t" | "b" | "idx; q=$2; t=""; b=""; idx=""; next}
       /Execution Time/{t=$3" ms"}
       /Buffers:/ && b==""{sub(/^ */,""); b=$0}
       /(using|Scan on) (idx_[a-z0-9_]+|ops\.request_log_[a-z0-9_]+)/{
           match($0,/(idx_[a-z0-9_]+|ops\.request_log_[a-z0-9_]+)/);
           n=substr($0,RSTART,RLENGTH); if(index(idx,n)==0) idx=idx" "n
       }
       END{print q" | "t" | "b" | "idx}' "$OUT/$f.txt"
done
