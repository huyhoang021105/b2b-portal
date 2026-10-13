#!/usr/bin/env python3
"""Merge one week-5 A/B/C run (build/w5-bench/<run>/) into the JSON written to bench/result-w5.json.

Checks, not just copies: every config must return the same `data` digests as A for every request (config C is
only valid if the view gives the table's rows), and ingest during each config is reconciled with the DB
(lost = acked by the client but missing in ops.ingest_event; duplicated = rows beyond distinct event_id).
"""
import json
import os
import platform
import subprocess
import sys
from datetime import datetime, timezone


def load(directory, name):
    path = os.path.join(directory, name)
    if not os.path.exists(path):
        return None
    with open(path) as f:
        text = f.read().strip()
    return json.loads(text) if text else None


def git(*args):
    return subprocess.run(["git", *args], capture_output=True, text=True).stdout.strip()


def ingest(directory, label):
    client, db = load(directory, f"ingest-{label}.json"), load(directory, f"ingest-db-{label}.json")
    if client is None or db is None:
        return {"status": "MISSING"}
    acked = client["acked_count"]
    return {"sent": client["total_events"], "acked": acked, "throughput_msg_per_sec": client["throughput_msg_per_sec"],
            "p95_event_delivery_ms": client["p95_latency_ms"], "pending": client["pending_count"],
            "db_rows": db["rows"], "db_distinct_event_ids": db["distinct_event_ids"],
            "lost": max(0, acked - db["distinct_event_ids"]), "duplicated": db["rows"] - db["distinct_event_ids"],
            "latency_kind": client["latency_kind"]}


def main():
    directory, run_id = sys.argv[1], sys.argv[2]
    configs = {"A": "rpt.fleet_daily_rollup, Redis off", "B": "rpt.fleet_daily_rollup + Redis cache",
               "C": "rpt.mv_fleet_trend (refreshed), Redis off"}
    apis = {label: load(directory, f"api-{label}.json") for label in ["A", "B", "C", "B-redis-down", "B-recovered"]}
    reference = apis["A"]["data_digests"]
    out = {"benchmark": "W5 A/B/C fleet-trend under ingest", "run_id": run_id,
           "generated_at": datetime.now(timezone.utc).isoformat(),
           "code": {"commit": git("rev-parse", "HEAD"), "branch": git("rev-parse", "--abbrev-ref", "HEAD"),
                    "dirty": bool(git("status", "--porcelain", "--untracked-files=no"))},
           "machine": {"os": platform.platform(), "cpus": os.cpu_count(),
                       "docker": subprocess.run(["docker", "version", "--format", "{{.Server.Version}}"],
                                                capture_output=True, text=True).stdout.strip()},
           "reproduce": "bash bench/run_w5_abc.sh  (RUN, WARMUP, MEASURE, THREADS, FALLBACK env vars)",
           "artifacts_dir": directory, "mv_rows": load(directory, "mv-rows.json"), "configs": {}}
    for label, api in apis.items():
        if api is None:
            out["configs"][label] = {"status": "MISSING"}
            continue
        mismatched = [p for p, d in api["data_digests"].items()
                      if d["status"] != 200 or d["sha256"] != reference.get(p, {}).get("sha256")]
        entry = {"read_path": configs.get(label[0]), "measure": api["measure"], "cold_pass": api.get("cold_pass"),
                 "cache_counter_delta": api["cache_counter_delta"],
                 "same_data_as_A": not mismatched, "mismatched_requests": mismatched,
                 "watermark": load(directory, f"watermark-{label}.json")}
        if label in ("A", "B", "C"):
            entry["ingest_during_measure"] = ingest(directory, label)
        out["configs"][label] = entry
        out["request_mix"] = api["request_mix"]
        out["load"] = {k: api[k] for k in ("endpoint", "threads", "warmup_s", "measure_s", "timeout_s")}
    json.dump(out, sys.stdout, indent=2)
    print()


if __name__ == "__main__":
    main()
