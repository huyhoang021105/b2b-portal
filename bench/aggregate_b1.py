#!/usr/bin/env python3
"""
aggregate_b1.py — merge the B1 results of every client replica and check them against the DB.

Each client prints one `RESULT_JSON {...}` line (client_generator.py --mode bench). This script
reads those lines from `docker compose logs client`, then counts the run's rows in
ops.ingest_event, because a client alone cannot prove what the server actually committed:

  lost_count        acked by the server (HTTP 200) but not in the DB  -> must be 0 (ACK after commit)
  duplicated_count  rows stored twice + ids the server flagged as duplicate although each was
                    sent once                                         -> must be 0 (idempotent ingest)
  rejected_count    requests that did not get HTTP 200 (timeout, 4xx, 5xx)

Usage (from the repo root, after the clients have exited):
  python3 bench/aggregate_b1.py --run-id w2-scale3
"""
import argparse, json, re, subprocess, sys
from datetime import datetime, timezone

RUN_ID_PATTERN = re.compile(r"^[A-Za-z0-9_-]{1,64}$")   # same rule as client_generator.py
LATENCY_BUCKET_MS = 0.1                                  # same resolution as client_generator.py
RESULT_PREFIX = "RESULT_JSON "

# :'run' is a psql variable, quoted as a literal by psql itself: no string concatenation into SQL
COUNT_SQL = """
SELECT payload->>'bench_client', count(*), count(DISTINCT event_id)
FROM ops.ingest_event
WHERE payload->>'bench_run' = :'run'
GROUP BY 1;
"""


def compose(*args: str, stdin: str | None = None) -> str:
    done = subprocess.run(["docker", "compose", *args], input=stdin, capture_output=True, text=True)
    if done.returncode != 0:
        sys.exit(f"docker compose {' '.join(args)} failed: {done.stderr.strip()}")
    return done.stdout


def client_results(run_id: str) -> list[dict]:
    logs = compose("logs", "--no-log-prefix", "client")
    results = [json.loads(line[len(RESULT_PREFIX):]) for line in logs.splitlines() if line.startswith(RESULT_PREFIX)]
    return [r for r in results if r.get("run_id") == run_id]


def db_counts(run_id: str, db_user: str, db_name: str) -> dict[str, tuple[int, int]]:
    out = compose("exec", "-T", "postgres", "psql", "-U", db_user, "-d", db_name, "-At", "-F", "|",
                  "-v", "ON_ERROR_STOP=1", "-v", f"run={run_id}", stdin=COUNT_SQL)
    counts = {}
    for line in out.splitlines():
        client, rows, distinct = line.split("|")
        counts[client] = (int(rows), int(distinct))
    return counts


def merged_p95(results: list[dict]) -> float:
    hist: dict[int, int] = {}
    for r in results:
        for bucket, n in r["latency_hist"].items():
            hist[int(bucket)] = hist.get(int(bucket), 0) + n
    total = sum(hist.values())
    if total == 0:
        return 0.0
    rank, seen = int(total * 0.95), 0
    for bucket in sorted(hist):
        seen += hist[bucket]
        if seen > rank:
            return round((bucket + 1) * LATENCY_BUCKET_MS, 2)   # upper edge of the bucket, never optimistic
    return 0.0


def summarize(run_id: str, results: list[dict], counts: dict[str, tuple[int, int]]) -> dict:
    per_client, lost, dup, rejected, acked = [], 0, 0, 0, 0
    for r in sorted(results, key=lambda r: r["client_id"]):
        rows, distinct = counts.get(r["client_id"], (0, 0))
        c_lost = max(0, r["acked_count"] - distinct)
        c_dup = (rows - distinct) + r["duplicated_count"]
        lost, dup, rejected, acked = lost + c_lost, dup + c_dup, rejected + r["lost_count"], acked + r["acked_count"]
        per_client.append({"client_id": r["client_id"], "acked": r["acked_count"], "db_rows": rows,
                           "rejected": r["lost_count"], "lost": c_lost, "duplicated": c_dup,
                           "throughput_msg_per_sec": r["throughput_msg_per_sec"], "p95_latency_ms": r["p95_latency_ms"]})
    elapsed = max(r["duration_seconds"] for r in results)
    return {
        "benchmark": "B1",
        "timestamp": datetime.now(timezone.utc).isoformat(),
        "run_id": run_id,
        "clients": len(results),
        "event_mix": {"telemetry.ping": 0.4, "ops.error": 0.3, "vehicle.state.changed": 0.3},
        "duration_seconds": round(elapsed, 2),
        "throughput_msg_per_sec": round(acked / elapsed, 2),
        "p95_latency_ms": merged_p95(results),
        "lost_count": lost,
        "duplicated_count": dup,
        "rejected_count": rejected,
        "total_requests": sum(r["total_requests"] for r in results),
        "db_rows": sum(rows for rows, _ in counts.values()),
        "per_client": per_client,
        "status": "PASS" if lost == 0 and dup == 0 and rejected == 0 else "FAIL",
    }


def main():
    p = argparse.ArgumentParser()
    p.add_argument("--run-id", required=True)
    p.add_argument("--expect-clients", type=int, default=3)
    p.add_argument("--db-user", default="b2b_portal")
    p.add_argument("--db-name", default="b2b_portal")
    p.add_argument("--output", default="bench/result-w2.json")
    args = p.parse_args()
    if not RUN_ID_PATTERN.match(args.run_id):
        p.error(f"--run-id must match {RUN_ID_PATTERN.pattern}")

    results = client_results(args.run_id)
    if len(results) != args.expect_clients:
        sys.exit(f"found {len(results)} client results for run {args.run_id!r}, expected {args.expect_clients} "
                 "(clients still running, or a replica crashed: check `docker compose ps -a client`)")

    summary = summarize(args.run_id, results, db_counts(args.run_id, args.db_user, args.db_name))
    with open(args.output, "w") as f:
        json.dump(summary, f, indent=2)
        f.write("\n")
    print(f"{summary['status']}: {summary['clients']} clients, {summary['throughput_msg_per_sec']} msg/s, "
          f"p95={summary['p95_latency_ms']}ms, lost={summary['lost_count']}, dup={summary['duplicated_count']}, "
          f"rejected={summary['rejected_count']} -> {args.output}")


if __name__ == "__main__":
    main()
