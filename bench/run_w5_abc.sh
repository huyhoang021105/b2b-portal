#!/usr/bin/env bash
# Week-5 benchmark A/B/C of GET /reports/fleet-trend while a client keeps ingesting (bench/README-w5.md).
# Isolated stack (project b2b-w5-bench); the demo stack is never touched. Artifacts: build/w5-bench/<run>/.
set -euo pipefail
cd "$(dirname "$0")/.."

RUN=${RUN:-w5-$(date -u +%Y%m%dT%H%M%SZ)}
WARMUP=${WARMUP:-10} MEASURE=${MEASURE:-60} THREADS=${THREADS:-8} FALLBACK=${FALLBACK:-30}
export W5_OUT="$PWD/build/w5-bench/$RUN" W5_UID=$(id -u) W5_GID=$(id -g)
# Bench-only bearer token for REPORT_API_TOKENS, random per run unless W5_BENCH_TOKEN is
# set (never commit a literal token: the gitleaks scan blocks it).
TOKEN=${W5_BENCH_TOKEN:-$(od -An -N16 -tx1 /dev/urandom | tr -d ' \n')}
export W5_BENCH_TOKEN=$TOKEN
DC=(docker compose -p b2b-w5-bench -f compose.w5-bench.yml)
mkdir -p "$W5_OUT"
log() { echo "[$(date -u +%H:%M:%S)] $*"; }
psql() { "${DC[@]}" exec -T postgres psql -U b2b_portal -d b2b_w5_bench -At -v ON_ERROR_STOP=1 "$@"; }

log "build jar and images (bench tags only)"
./gradlew bootJar -x test -q
docker build -q -t b2b-w5-bench-app -f - . >/dev/null <<'DOCKERFILE'
FROM eclipse-temurin:17-jre
RUN apt-get update && apt-get install -y --no-install-recommends wget && rm -rf /var/lib/apt/lists/*
COPY build/libs/report-service-0.0.1-SNAPSHOT.jar /app/app.jar
ENTRYPOINT ["java", "-jar", "/app/app.jar"]
DOCKERFILE
docker build -q -t b2b-w5-bench-client client-generator >/dev/null

log "fresh bench stack, seed 30 days, run daily jobs (MV refreshed per rollup)"
"${DC[@]}" --profile seed --profile load down -v --remove-orphans >/dev/null 2>&1 || true
W5_CACHE=false W5_MV=false "${DC[@]}" up -d --wait postgres redis app
"${DC[@]}" run --rm client --mode push --days 30 --push-delay 0 > "$W5_OUT/seed-client.log"
"${DC[@]}" run --rm jobs > "$W5_OUT/seed-jobs.log" 2>&1

run_config() {   # label cache mv
  local label=$1
  log "config $label (cache=$2 mv=$3)"
  W5_CACHE=$2 W5_MV=$3 "${DC[@]}" up -d --wait --force-recreate app
  "${DC[@]}" exec -T redis redis-cli FLUSHALL >/dev/null
  psql -c "SELECT json_build_object('rollup_last_finished', max(finished_at) FILTER (WHERE job_name='fleet_daily_rollup'),
           'mv_last_refresh_started', max(started_at) FILTER (WHERE job_name='mv_fleet_trend_refresh' AND status='SUCCESS'),
           'rollup_runs', count(*) FILTER (WHERE job_name='fleet_daily_rollup'))
           FROM ops.job_run_log" > "$W5_OUT/watermark-$label.json"
  local duration=$(( WARMUP + MEASURE + 5 ))
  "${DC[@]}" run -d --name "b2b-w5-ingest-$label" client --mode bench --duration "$duration" \
      --run-id "$RUN-$label" --client-id "ingest-$label" --result-file "/bench/ingest-$label.json" >/dev/null
  "${DC[@]}" run --rm apiload --token "$TOKEN" --label "$label" --cold --threads "$THREADS" \
      --warmup "$WARMUP" --measure "$MEASURE" --out "/out/api-$label.json"
  docker wait "b2b-w5-ingest-$label" >/dev/null && docker rm "b2b-w5-ingest-$label" >/dev/null
  # SQL on stdin: psql quotes :'run' itself (variables are not expanded in -c).
  psql -v run="$RUN-$label" > "$W5_OUT/ingest-db-$label.json" <<'SQL'
SELECT json_build_object('rows', count(*), 'distinct_event_ids', count(DISTINCT event_id))
FROM ops.ingest_event WHERE payload->>'bench_run' = :'run';
SQL
}

run_config A false false
run_config B true false
log "config B with Redis paused, then recovered"
REDIS_ID=$("${DC[@]}" ps -q redis)
docker pause "$REDIS_ID" >/dev/null
"${DC[@]}" run --rm apiload --token "$TOKEN" --label B-redis-down --threads "$THREADS" --warmup 0 \
    --measure "$FALLBACK" --out /out/api-B-redis-down.json || true
docker unpause "$REDIS_ID" >/dev/null
"${DC[@]}" run --rm apiload --token "$TOKEN" --label B-recovered --threads "$THREADS" --warmup 5 \
    --measure "$FALLBACK" --out /out/api-B-recovered.json
run_config C false true
psql -c "SELECT json_build_object('mv_rows', (SELECT count(*) FROM rpt.mv_fleet_trend),
         'table_rows', (SELECT count(*) FROM rpt.fleet_daily_rollup))" > "$W5_OUT/mv-rows.json"

log "aggregate"
python3 bench/aggregate_w5.py "$W5_OUT" "$RUN" > "${RESULT:-bench/result-w5.json}"
[ "${KEEP:-0}" = 1 ] || "${DC[@]}" --profile seed --profile load down -v --remove-orphans >/dev/null 2>&1
log "done: ${RESULT:-bench/result-w5.json}, artifacts in $W5_OUT"
