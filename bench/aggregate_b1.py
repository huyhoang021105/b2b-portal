#!/usr/bin/env python3
"""
aggregate_b1.py — merge the B1 results of every client replica and check them against the DB.

Each client prints one `RESULT_JSON {...}` line (client_generator.py --mode bench). This script
reads those lines from `docker compose logs client`, then counts the run's rows in
ops.ingest_event, because a client alone cannot prove what the server actually committed:

  lost_count        expected manifest IDs missing from the DB
  unexpected_count  DB IDs outside the expected per-client streams
  duplicated_count  duplicate DB rows; duplicate ACKs after retry are informational
  rejected_count    events still unacknowledged by the client; DB reconciliation resolves ambiguity

Usage (from the repo root, after the clients have exited):
  python3 bench/aggregate_b1.py --run-id w4-scale3
"""
import argparse, hashlib, json, re, subprocess, sys
from datetime import datetime, timezone
from uuid import uuid5, NAMESPACE_DNS

RUN_ID_PATTERN = re.compile(r"^[A-Za-z0-9_-]{1,64}$")   # same rule as client_generator.py
LATENCY_BUCKET_MS = 0.1                                  # same resolution as client_generator.py
RESULT_PREFIX = "RESULT_JSON "

# :'run' is a psql variable, quoted as a literal by psql itself: no string concatenation into SQL
COUNT_SQL = """
SELECT payload->>'bench_client', event_id
FROM ops.ingest_event
WHERE payload->>'bench_run' = :'run'
ORDER BY 1, 2;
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


def db_counts(run_id: str, db_user: str, db_name: str) -> dict[str, list[str]]:
    out = compose("exec", "-T", "postgres", "psql", "-U", db_user, "-d", db_name, "-At", "-F", "|",
                  "-v", "ON_ERROR_STOP=1", "-v", f"run={run_id}", stdin=COUNT_SQL)
    counts = {}
    for line in out.splitlines():
        client, event_id = line.split("|")
        counts.setdefault(client, []).append(event_id)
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


def summarize(run_id: str, results: list[dict], counts: dict[str, list[str]]) -> dict:
    if not results or len({r["client_id"] for r in results}) != len(results):
        raise ValueError("one result per distinct client is required")
    per_client, lost, dup, rejected, acked, expected_total = [], 0, 0, 0, 0, 0
    unexpected = sum(len(ids) for client, ids in counts.items() if client not in {r["client_id"] for r in results})
    for r in sorted(results, key=lambda r: r["client_id"]):
        ids = counts.get(r["client_id"], [])
        rows, distinct = len(ids), len(set(ids))
        # Reconstruct the deterministic manifest independently of successful ACKs.
        expected = [str(uuid5(uuid5(NAMESPACE_DNS, "b2b-portal.j2.internal"),
                    f"bench-{run_id}-{r['client_id']}-seq{i}"))
                    for i in range(1, r.get("total_events", r["total_requests"]) + 1)]
        digest = hashlib.sha256("".join(eid + "\n" for eid in expected).encode()).hexdigest()
        if r.get("manifest_sha256", digest) != digest:
            raise ValueError("manifest digest does not match the declared event stream")
        c_lost, c_unexpected = len(set(expected) - set(ids)), len(set(ids) - set(expected))
        c_dup = rows - distinct  # Duplicate ACKs on retry are not duplicate DB rows.
        unexpected, expected_total = unexpected + c_unexpected, expected_total + len(expected)
        lost, dup, rejected, acked = lost + c_lost, dup + c_dup, rejected + r["lost_count"], acked + r["acked_count"]
        per_client.append({"client_id": r["client_id"], "acked": r["acked_count"], "db_rows": rows,
                           "rejected": r["lost_count"], "lost": c_lost, "duplicated": c_dup, "unexpected": c_unexpected,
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
        "unexpected_count": unexpected,
        "pending_count": lost,
        "total_events": expected_total,
        "duplicate_ack_count": sum(r.get("duplicate_ack_count", r.get("duplicated_count", 0)) for r in results),
        "latency_kind": "event_delivery_including_retries",
        "total_requests": sum(r["total_requests"] for r in results),
        "db_rows": sum(len(ids) for ids in counts.values()),
        "per_client": per_client,
        "status": "PASS" if expected_total > 0 and lost == 0 and dup == 0 and unexpected == 0 else "FAIL",
    }


def main():
    p = argparse.ArgumentParser()
    p.add_argument("--run-id", required=True)
    p.add_argument("--expect-clients", type=int, default=3)
    p.add_argument("--db-user", default="b2b_portal")
    p.add_argument("--db-name", default="b2b_portal")
    p.add_argument("--output", default="bench/result-w4.json")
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
    if summary["status"] != "PASS":
        sys.exit(1)


if __name__ == "__main__":
    main()
