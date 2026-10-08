#!/usr/bin/env python3
"""
client_generator.py — Generator & Benchmark Runner for Track J2
Telemetry (7 data_status, revision 2) + Ops Error (6 sources, 02:00 AM spike)
"""
import argparse, hashlib, json, os, random, re, socket, time, urllib.error, urllib.request
from datetime import datetime, timedelta, timezone
from uuid import UUID, uuid5, NAMESPACE_DNS

from fleet_generator import (
    build_parser as fleet_parser,
    generate_events as fleet_events,
    ground_truth as fleet_ground_truth,
    is_under as fleet_is_under,
)

NS_J2 = uuid5(NAMESPACE_DNS, "b2b-portal.j2.internal")
DATA_STATUSES = ["COMPLETE", "MISSING_START", "MISSING_END", "NO_DATA", "INVALID_READING", "PARTIAL", "HOLDER_CHANGED"]
ERROR_SOURCES = [
    ("VEHICLE_COMMAND", "fleet", ["iot_gateway_timeout", "device_unreachable"], "VEHICLE"),
    ("ASSIGNMENT_BATCH_LINE", "driver", ["driver_already_assigned", "sync_failed"], "DRIVER"),
    ("ORG_SYNC_RUN", "identity", ["oneprofile_unauthorized", "org_sync_timeout"], "ORGANIZATION"),
    ("EXPORT_JOB", "report", ["export_storage_full", "query_timeout"], "REPORT"),
    ("OUTBOX_EVENT", "event_relay", ["max_retries_exceeded", "broker_unavailable"], "EVENT"),
    ("AUDIT_LOG", "authz", ["policy_deny", "unauthorized_scope"], "USER"),
]
VN_TZ = timezone(timedelta(hours=7))  # Asia/Ho_Chi_Minh report timezone (Decision 006 §2)
START_DATE = datetime(2026, 8, 24, 0, 0, tzinfo=VN_TZ)  # Same 30-day window as fleet generator
VEHICLE_ID_BASE = 1000  # Vehicle ids 1001..1200 (BIGINT, Decision 006 §5)

# Fixed 7-node tenant tree shared with J1 (Decision 007 §5)
TENANTS = [
    "vn",
    "vn.xanh_ha_noi",
    "vn.xanh_ha_noi.cau_giay",
    "vn.xanh_ha_noi.long_bien",
    "vn.gsm_sai_gon",
    "vn.gsm_sai_gon.quan_1",
    "vn.gsm_sai_gon.quan_7",
]
BRANCHES = [
    "vn.xanh_ha_noi.cau_giay",
    "vn.xanh_ha_noi.long_bien",
    "vn.gsm_sai_gon.quan_1",
    "vn.gsm_sai_gon.quan_7",
]
REGIONS = ["vn.xanh_ha_noi", "vn.gsm_sai_gon"]

# Bench-only vehicles, far above the fleet generator's 1001..1200 so they never mix with its ground truth
BENCH_VEHICLE_ID_BASE = 9_000_000
BENCH_ID_PATTERN = re.compile(r"^[A-Za-z0-9_-]{1,64}$")
LATENCY_BUCKET_MS = 0.1   # histogram resolution, lets bench/aggregate_b1.py merge p95 across clients


def event_id(key: str) -> str:
    return str(uuid5(NS_J2, key))


def fingerprint(source: str, component: str, code: str, rtype: str, rid: str) -> str:
    return hashlib.sha256(f"{source}:{component}:{code}:{rtype}:{rid}".encode()).hexdigest()[:32]


def generate_dataset(seed: int = 42, days: int = 30, num_vehicles: int = 200):
    rng = random.Random(seed)
    base = START_DATE
    telemetry, errors, fps = [], [], {}
    gt = {
        "metadata": {"seed": seed, "days": days, "vehicles": num_vehicles, "base_date": base.isoformat()},
        "telemetry_stats": {"total": 0, "status_dist": {s: 0 for s in DATA_STATUSES}, "rev1": 0, "rev2": 0, "alerts": 0},
        "error_stats": {"total": 0, "sources": {s[0]: 0 for s in ERROR_SOURCES}, "spike_02_count": 0, "fingerprints_count": 0, "top_fingerprints": {}}
    }
    # Load fleet snapshots to ensure 100% contract alignment on active vehicles and tenant paths.
    # Fleet generator requires at least 30 days and 200 vehicles to satisfy scenario constraints.
    fleet_days = max(days, 30)
    fleet_vehicles = max(num_vehicles, 200)
    f_args = fleet_parser().parse_args(["--seed", str(seed), "--days", str(fleet_days), "--vehicles", str(fleet_vehicles)])
    f_events = fleet_events(f_args)
    fleet_snaps, _ = fleet_ground_truth(f_events, fleet_days)

    # 1. Telemetry ping
    weights = [0.80, 0.04, 0.04, 0.03, 0.02, 0.04, 0.03]
    day_vehicle_metrics = {}
    for d in range(days):
        day_date = base + timedelta(days=d)
        day_snap = fleet_snaps[d]
        day_vehicle_metrics[d] = {}
        for vid in sorted(day_snap.keys()):
            v_tenant = day_snap[vid]["tenant_path"]
            v = vid - VEHICLE_ID_BASE
            st = rng.choices(DATA_STATUSES, weights=weights, k=1)[0]
            gt["telemetry_stats"]["status_dist"][st] += 1
            odo = round(10000.0 + d * 65.0 + v * 12.5 + rng.uniform(-5, 10), 2)
            soh = round(max(70.0, 98.0 - d * 0.05 - v * 0.04), 2)
            temp = round(32.0 + (rng.uniform(24, 36) if rng.random() < 0.02 else rng.uniform(0, 18)), 2)
            if temp > 55.0 or soh < 80.0: gt["telemetry_stats"]["alerts"] += 1
            occ = (day_date + timedelta(hours=rng.randint(6, 22), minutes=rng.randint(0, 59))).isoformat()
            telemetry.append({
                "event_id": event_id(f"tel-d{d}-v{vid}-r1"), "occurred_at": occ, "event_type": "telemetry.ping",
                "tenant_path": v_tenant,
                "payload": {"vehicle_id": vid, "odometer": odo, "soh": soh, "cell_temp_max": temp, "revision": 1, "data_status": st}
            })
            gt["telemetry_stats"]["rev1"] += 1
            day_vehicle_metrics[d][vid] = {"tenant_path": v_tenant, "soh": soh, "temp": temp, "odo": odo}
            if d < days - 1 and rng.random() < 0.05:  # Late telemetry revision 2
                rng.randint(1, 4)  # Keep seeded draws stable; reception D+1 is controlled by sender/test clock.
                late_occ = occ  # occurred_at is the measurement time on D, never the reception time.
                odo_r2 = round(odo + 25.0, 2)
                telemetry.append({
                    "event_id": event_id(f"tel-d{d}-v{vid}-r2"), "occurred_at": late_occ, "event_type": "telemetry.ping",
                    "tenant_path": v_tenant,
                    "payload": {"vehicle_id": vid, "odometer": odo_r2, "soh": soh, "cell_temp_max": temp, "revision": 2, "data_status": "COMPLETE"}
                })
                gt["telemetry_stats"]["rev2"] += 1
                day_vehicle_metrics[d][vid]["odo"] = odo_r2
    gt["telemetry_stats"]["total"] = len(telemetry)

    # Telemetry daily rollup ground truth (aligned with fleet rollup)
    telemetry_rollup = []
    for d in range(days):
        day_str = (base + timedelta(days=d)).date().isoformat()
        day_snap = fleet_snaps[d]
        for scope in TENANTS:
            in_scope_vids = [vid for vid, r in day_snap.items() if fleet_is_under(r["tenant_path"], scope)]
            v_total = len(in_scope_vids)
            v_reporting = v_total
            v_silent = 0
            rep_rate = round(v_reporting / v_total, 4) if v_total > 0 else None
            metrics = [day_vehicle_metrics[d][vid] for vid in in_scope_vids]
            soh_alerts = sum(1 for m in metrics if m["soh"] < 80.0)
            temp_alerts = sum(1 for m in metrics if m["temp"] > 55.0)
            avg_soh = round(sum(m["soh"] for m in metrics) / v_total, 2) if v_total > 0 else None
            telemetry_rollup.append({
                "snapshot_date": day_str,
                "scope_path": scope,
                "vehicles_total": v_total,
                "vehicles_reporting": v_reporting,
                "vehicles_silent": v_silent,
                "reporting_rate": rep_rate,
                "avg_soh_pct": avg_soh,
                "vehicles_soh_below_80": soh_alerts,
                "vehicles_temp_alert": temp_alerts
            })
    gt["telemetry_daily_rollup"] = telemetry_rollup

    # 2. Ops errors (50k req/day with 02:00 spike)
    for d in range(days):
        day_date = base + timedelta(days=d)
        for h in range(24):
            count = rng.randint(180, 260) if h == 2 else rng.randint(12, 28)
            if h == 2: gt["error_stats"]["spike_02_count"] += count
            for e_idx in range(count):
                src, comp, codes, rtype = rng.choice(ERROR_SOURCES)
                code, rid = rng.choice(codes), f"RES_{rng.randint(1, 20):03d}"
                fp = fingerprint(src, comp, code, rtype, rid)
                fps[fp] = fps.get(fp, 0) + 1
                gt["error_stats"]["sources"][src] += 1
                gt["error_stats"]["total"] += 1
                occ = (day_date + timedelta(hours=h, minutes=rng.randint(0, 59), seconds=rng.randint(0, 59))).isoformat()
                errors.append({
                    "event_id": event_id(f"err-d{d}-h{h}-e{e_idx}"), "occurred_at": occ, "event_type": "ops.error",
                    "tenant_path": rng.choice(TENANTS),
                    "payload": {"source": src, "component": comp, "error_code": code, "resource_type": rtype, "resource_id": rid, "correlation_id": f"corr-{e_idx}"}
                })
                if src == "OUTBOX_EVENT":
                    errors[-1]["payload"].update(status="FAILED", retry_count=4)
    gt["error_stats"]["fingerprints_count"] = len(fps)
    gt["error_stats"]["top_fingerprints"] = dict(sorted(fps.items(), key=lambda x: x[1], reverse=True)[:20])
    return telemetry, errors, gt


def post_event(url: str, event: dict, timeout: float = 3.0) -> tuple[int, bool]:
    try:
        req = urllib.request.Request(url, data=json.dumps(event).encode(), headers={"Content-Type": "application/json"})
        with urllib.request.urlopen(req, timeout=timeout) as res:
            return res.status, json.loads(res.read().decode()).get("is_duplicate", False)
    except urllib.error.HTTPError as e: return e.code, False
    except Exception: return 0, False


def post_event_with_retry(url: str, event: dict, max_attempts: int = 5,
                          backoff: float = 0.1) -> tuple[int, bool, int]:
    if max_attempts < 1 or not 0 <= backoff <= 60:
        raise ValueError("max_attempts must be positive; backoff must be between 0 and 60 seconds")
    for attempt in range(1, max_attempts + 1):
        status, duplicate = post_event(url, event)
        if status == 200 or not (status == 0 or status == 429 or 500 <= status < 600):
            return status, duplicate, attempt
        if attempt < max_attempts:
            delay = min(5.0, backoff * 2 ** min(attempt - 1, 10))
            time.sleep(random.uniform(delay / 2, delay))
    return status, duplicate, attempt


def bench_event(rng: random.Random, eid: str, seq: int, marker: dict) -> dict:
    """One bench message: 40% telemetry.ping, 30% ops.error, 30% vehicle.state.changed (J1)."""
    now, tenant, pick = datetime.now(timezone.utc).isoformat(), rng.choice(TENANTS), rng.random()
    if pick < 0.4:
        return {"event_id": eid, "occurred_at": now, "event_type": "telemetry.ping", "tenant_path": tenant,
                "payload": {"vehicle_id": VEHICLE_ID_BASE + rng.randint(1, 200), "odometer": 15000.0 + seq * 0.1, "soh": 95.0, "cell_temp_max": 35.0, "revision": 1, "data_status": "COMPLETE", **marker}}
    if pick < 0.7:
        src, comp, codes, rtype = rng.choice(ERROR_SOURCES)
        return {"event_id": eid, "occurred_at": now, "event_type": "ops.error", "tenant_path": tenant,
                "payload": {"source": src, "component": comp, "error_code": rng.choice(codes), "resource_type": rtype, "resource_id": "RES_001", "correlation_id": f"corr-{seq}", **({"status": "FAILED", "retry_count": 4} if src == "OUTBOX_EVENT" else {}), **marker}}
    vid = BENCH_VEHICLE_ID_BASE + rng.randint(1, 200)
    return {"event_id": eid, "occurred_at": now, "event_type": "vehicle.state.changed", "tenant_path": tenant,
            "payload": {"vehicle_id": vid, "vin": f"RLLV{vid:013d}", "license_plate": None, "model_code": "VF_5", "organization_id": None,
                        "status": rng.choice(["OPERATIONAL", "MAINTENANCE"]), "status_reason": None, "lock_state": "UNLOCKED",
                        "sync_status": "LINKED", "driver_id": None, "deleted_at": None, **marker}}


def run_benchmark(target_url: str, duration_sec: int = 60, seed: int = 42, result_file: str = "bench/result-w4.json",
                  client_id: str = "local", run_id: str = "local", max_attempts: int = 5, backoff: float = 0.1, drain_budget: float = 120):
    if duration_sec <= 0 or not 0 <= drain_budget <= 600 or any(not BENCH_ID_PATTERN.fullmatch(v) for v in (run_id, client_id)):
        raise ValueError("duration must be positive; run/client IDs must be safe unique identifiers")
    print(f"[*] Starting B1 Benchmark against {target_url} for {duration_sec}s (seed={seed}, run={run_id}, client={client_id})")
    # Per-client stream: with --scale client=3 every replica must send different event_ids,
    # otherwise the server correctly reports 2/3 of them as duplicates and the run looks broken.
    rng = random.Random(f"{seed}-{client_id}")
    marker = {"bench_run": run_id, "bench_client": client_id}   # lets aggregate_b1.py count this run's rows in the DB
    start_time, latencies, hist, success, lost, dups, seq = time.monotonic(), [], {}, 0, 0, 0, 0
    attempts, manifest_hash = 0, hashlib.sha256()
    pending = []
    def latency(started):
        value = (time.monotonic() - started) * 1000.0
        latencies.append(value)
        bucket = int(value / LATENCY_BUCKET_MS)
        hist[bucket] = hist.get(bucket, 0) + 1
    os.makedirs(os.path.dirname(result_file) or ".", exist_ok=True)
    manifest_path = os.path.join(os.path.dirname(result_file), f"manifest-{run_id}-{client_id}.jsonl")
    with open(manifest_path, "w") as manifest:
        while time.monotonic() - start_time < duration_sec:
            seq += 1
            event = bench_event(rng, event_id(f"bench-{run_id}-{client_id}-seq{seq}"), seq, marker)
            manifest.write(json.dumps({"event_id": event["event_id"]}) + "\n")
            manifest.flush()  # Record the expected ID before its first network attempt.
            manifest_hash.update((event["event_id"] + "\n").encode())
            t0 = time.monotonic()
            status, is_dup, used = post_event_with_retry(target_url, event, max_attempts, backoff)
            attempts += used
            if status == 200:
                latency(t0)
                success += 1
                if is_dup: dups += 1
            elif status == 0 or status == 429 or 500 <= status < 600:
                pending.append((event, t0))
                time.sleep(min(0.1, backoff))
            else:
                latency(t0)
                lost += 1
    emission_elapsed = time.monotonic() - start_time
    drain_started = time.monotonic() if pending else 0
    while pending and time.monotonic() - drain_started < drain_budget:
        remaining = drain_budget - (time.monotonic() - drain_started)
        if remaining <= 0: break
        event, t0 = pending.pop(0)
        status, is_dup = post_event(target_url, event, timeout=min(3.0, remaining))
        attempts += 1
        if status == 200:
            latency(t0)
            success += 1
            if is_dup: dups += 1
        elif status == 0 or status == 429 or 500 <= status < 600:
            pending.append((event, t0))
            time.sleep(min(0.1, backoff, max(0, drain_budget - (time.monotonic() - drain_started))))
        else:
            latency(t0)
            lost += 1
    for _, t0 in pending: latency(t0)
    lost += len(pending)
    elapsed = time.monotonic() - start_time
    latencies.sort()
    p95 = round(latencies[int(len(latencies) * 0.95)], 2) if latencies else 0.0
    throughput = round(success / elapsed, 2) if elapsed > 0 else 0.0
    print(f"[*] Finished: {throughput} msg/s, p95={p95}ms, lost={lost}, dups={dups}")
    result = {"benchmark": "B1", "timestamp": datetime.now(timezone.utc).isoformat(), "run_id": run_id, "client_id": client_id,
              "duration_seconds": elapsed, "throughput_msg_per_sec": throughput, "p95_latency_ms": p95,
              "emission_seconds": emission_elapsed, "drain_budget_seconds": drain_budget,
              "recovery_seconds": max(0, elapsed - emission_elapsed), "recovery_kind": "post_emission_drain", "pending_count": len(pending),
              "lost_count": lost, "duplicated_count": 0, "duplicate_ack_count": dups,
              "acked_count": success, "total_events": seq, "total_requests": attempts,
              "manifest_path": manifest_path, "manifest_sha256": manifest_hash.hexdigest(),
              "latency_kind": "event_delivery_including_retries",
              "latency_hist": {str(k): v for k, v in sorted(hist.items())},
              "status": "DELIVERED" if lost == 0 and seq > 0 else "PENDING_DB_CHECK"}
    # Single line on stdout so `docker compose logs client` carries every replica's result to the host
    print("RESULT_JSON " + json.dumps(result, separators=(",", ":")), flush=True)
    with open(result_file, "w") as f:
        json.dump(result, f, indent=2)


def main():
    p = argparse.ArgumentParser()
    p.add_argument("--mode", choices=["export", "bench", "push"], default="export")
    p.add_argument("--seed", type=int, default=42)
    p.add_argument("--days", type=int, default=30, help="shared demo window for export/push (1..30 days)")
    p.add_argument("--telemetry-only", action="store_true", help="push telemetry without changing Fleet/Ops events")
    p.add_argument("--push-delay", type=float, default=0.01, help="seconds between pushed events (0..1)")
    p.add_argument("--url", default=os.getenv("INGEST_URL", "http://localhost:8080/api/v1/events"))
    p.add_argument("--duration", type=int, default=60)
    p.add_argument("--drain-budget", type=float, default=120)
    p.add_argument("--max-attempts", type=int, default=5)
    p.add_argument("--retry-backoff", type=float, default=0.1)
    p.add_argument("--output", default="client-generator/ground_truth_telemetry.json")
    p.add_argument("--result-file", default="bench/result-w4.json")
    p.add_argument("--run-id", default=os.getenv("BENCH_RUN_ID", "local"), help="shared by all clients of one bench run")
    # Default = container hostname, which differs per replica under --scale client=N
    p.add_argument("--client-id", default=os.getenv("CLIENT_ID") or socket.gethostname())
    args = p.parse_args()
    if not 1 <= args.days <= 30 or not 0 <= args.push_delay <= 1:
        p.error("--days must be 1..30 and --push-delay must be 0..1")
    if args.telemetry_only and args.mode != "push":
        p.error("--telemetry-only requires --mode push")
    if args.max_attempts < 1 or not 0 <= args.retry_backoff <= 60:
        p.error("--max-attempts must be positive; --retry-backoff must be between 0 and 60")
    for name, value in (("--run-id", args.run_id), ("--client-id", args.client_id)):
        if not BENCH_ID_PATTERN.match(value):
            p.error(f"{name} must match {BENCH_ID_PATTERN.pattern}, got {value!r}")

    if args.mode == "export":
        _, _, gt = generate_dataset(seed=args.seed, days=args.days, num_vehicles=200)
        os.makedirs(os.path.dirname(args.output), exist_ok=True)
        with open(args.output, "w") as f: json.dump(gt, f, indent=2)
        print(f"[+] Ground truth exported to {args.output} (Telemetry={gt['telemetry_stats']['total']}, Errors={gt['error_stats']['total']}, Spike_02={gt['error_stats']['spike_02_count']})")
    elif args.mode == "bench":
        run_benchmark(args.url, args.duration, args.seed, result_file=args.result_file, client_id=args.client_id, run_id=args.run_id,
                      max_attempts=args.max_attempts, backoff=args.retry_backoff, drain_budget=args.drain_budget)
    elif args.mode == "push":
        tel, err, _ = generate_dataset(args.seed, days=args.days, num_vehicles=200)
        events = tel
        if not args.telemetry_only:
            fleet = fleet_events(fleet_parser().parse_args(["--seed", str(args.seed)]))
            end = START_DATE + timedelta(days=args.days)
            events = tel + err + [e for e in fleet if datetime.fromisoformat(e["occurred_at"]) < end]
        random.Random(args.seed).shuffle(events)
        for idx, ev in enumerate(events):
            status, _, _ = post_event_with_retry(args.url, ev, args.max_attempts, args.retry_backoff)
            if status != 200:
                raise SystemExit(f"event {ev['event_id']} not acknowledged (HTTP {status}); replay with the same seed")
            if (idx + 1) % 100 == 0: print(f"[*] Pushed {idx + 1} events")
            time.sleep(args.push_delay)
        print(f"[+] Acknowledged {len(events)} events over {args.days} days")


if __name__ == "__main__":
    main()
