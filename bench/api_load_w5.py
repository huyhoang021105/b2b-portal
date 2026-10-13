#!/usr/bin/env python3
"""Week-5 API load for GET /reports/fleet-trend (stdlib only).

Fixed request mix (every scope x two ranges), round-robin over N threads: optional cold pass (each request once,
in order), warmup (not recorded), then a fixed measure window. Writes one JSON with latency percentiles,
throughput, status counts, the report.cache counter delta and a digest of each request's `data`, so runs of
configs A/B/C can be checked to return the same rows.
"""
import argparse
import hashlib
import itertools
import json
import re
import threading
import time
import urllib.error
import urllib.request

SCOPES = ["vn", "vn.xanh_ha_noi", "vn.xanh_ha_noi.cau_giay", "vn.xanh_ha_noi.long_bien",
          "vn.gsm_sai_gon", "vn.gsm_sai_gon.quan_1", "vn.gsm_sai_gon.quan_7"]
RANGES = [("2026-09-16", "2026-09-22"), ("2026-08-24", "2026-09-22")]
CACHE_LINE = re.compile(r'^report_cache_total\{[^}]*result="(\w+)"[^}]*\}\s+([0-9.eE+]+)', re.M)


def mix():
    return [f"/reports/fleet-trend?scope_path={s}&from={f}&to={t}" for s in SCOPES for f, t in RANGES]


def call(base, path, token, timeout):
    req = urllib.request.Request(base + path, headers={"Authorization": "Bearer " + token})
    start = time.perf_counter()
    try:
        with urllib.request.urlopen(req, timeout=timeout) as res:
            body = res.read()
            return res.status, (time.perf_counter() - start) * 1000, body
    except urllib.error.HTTPError as e:
        return e.code, (time.perf_counter() - start) * 1000, b""
    except Exception:
        return 0, (time.perf_counter() - start) * 1000, b""


def cache_counters(base):
    try:
        with urllib.request.urlopen(base + "/actuator/prometheus", timeout=5) as res:
            text = res.read().decode()
    except Exception:
        return {}
    return {k: float(v) for k, v in CACHE_LINE.findall(text)}


def pct(sorted_ms, q):
    if not sorted_ms:
        return None
    return round(sorted_ms[min(len(sorted_ms) - 1, int(len(sorted_ms) * q))], 2)


def summary(latencies, statuses, seconds):
    ms = sorted(latencies)
    return {"requests": len(ms), "p50_ms": pct(ms, 0.50), "p95_ms": pct(ms, 0.95), "p99_ms": pct(ms, 0.99),
            "max_ms": round(ms[-1], 2) if ms else None,
            "mean_ms": round(sum(ms) / len(ms), 2) if ms else None,
            "throughput_rps": round(len(ms) / seconds, 2) if seconds > 0 else 0.0,
            "status_counts": {str(k): v for k, v in sorted(statuses.items())}}


def load(base, token, paths, threads, warmup, measure, timeout):
    counter = itertools.count()
    lock = threading.Lock()
    latencies, statuses = [], {}
    started = time.monotonic()
    measure_from, stop_at = started + warmup, started + warmup + measure

    def worker():
        while True:
            now = time.monotonic()
            if now >= stop_at:
                return
            status, ms, _ = call(base, paths[next(counter) % len(paths)], token, timeout)
            if now >= measure_from:
                with lock:
                    latencies.append(ms)
                    statuses[status] = statuses.get(status, 0) + 1

    pool = [threading.Thread(target=worker) for _ in range(threads)]
    for t in pool:
        t.start()
    for t in pool:
        t.join()
    return summary(latencies, statuses, measure)


def digests(base, token, paths, timeout):
    out = {}
    for path in paths:
        status, _, body = call(base, path, token, timeout)
        data = json.loads(body)["data"] if status == 200 else None
        out[path] = {"status": status, "rows": len(data) if data is not None else None,
                     "sha256": hashlib.sha256(json.dumps(data, sort_keys=True).encode()).hexdigest()}
    return out


def main():
    p = argparse.ArgumentParser()
    p.add_argument("--base", default="http://app:8080")
    p.add_argument("--token", required=True)
    p.add_argument("--label", required=True)
    p.add_argument("--threads", type=int, default=8)
    p.add_argument("--warmup", type=float, default=10)
    p.add_argument("--measure", type=float, default=60)
    p.add_argument("--timeout", type=float, default=10)
    p.add_argument("--cold", action="store_true", help="first request each, in order, before warmup")
    p.add_argument("--out", required=True)
    a = p.parse_args()
    paths = mix()
    result = {"label": a.label, "endpoint": "GET /reports/fleet-trend", "request_mix": paths,
              "threads": a.threads, "warmup_s": a.warmup, "measure_s": a.measure, "timeout_s": a.timeout}
    before = cache_counters(a.base)
    if a.cold:
        cold, statuses = [], {}
        for path in paths:
            status, ms, _ = call(a.base, path, a.token, a.timeout)
            cold.append(ms)
            statuses[status] = statuses.get(status, 0) + 1
        result["cold_pass"] = summary(cold, statuses, sum(cold) / 1000)
    result["measure"] = load(a.base, a.token, paths, a.threads, a.warmup, a.measure, a.timeout)
    after = cache_counters(a.base)
    result["cache_counter_delta"] = {k: after.get(k, 0) - before.get(k, 0) for k in sorted(set(before) | set(after))}
    result["data_digests"] = digests(a.base, a.token, paths, a.timeout)
    with open(a.out, "w") as f:
        json.dump(result, f, indent=2)
    m = result["measure"]
    print(f"[{a.label}] n={m['requests']} p50={m['p50_ms']} p95={m['p95_ms']} p99={m['p99_ms']} "
          f"rps={m['throughput_rps']} status={m['status_counts']}", flush=True)


if __name__ == "__main__":
    main()
