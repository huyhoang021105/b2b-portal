#!/usr/bin/env python3
"""
fleet_generator.py — vehicle.state.changed events + fleet ground truth (Track J1)

Two independent halves, on purpose:
  1. simulate()        : plays 30 days of fleet life and emits full-state events (decision 007)
  2. ground_truth()    : reads ONLY the event list and applies the rules of decision 006 §4

If the two halves disagreed, the ground truth would still match the definitions,
because it never looks at the simulator's internal state.
"""
import argparse, json, random
from datetime import date, datetime, timedelta, timezone
from uuid import NAMESPACE_DNS, uuid5

NS_J1 = uuid5(NAMESPACE_DNS, "b2b-portal.j1.internal")
VN_TZ = timezone(timedelta(hours=7))          # report timezone, decision 006 §2
START_DATE = date(2026, 8, 24)                # same 30-day window as J2's generator
VEHICLE_ID_BASE = 1000                        # vehicle ids 1001..1200 (BIGINT, decision 006 §5)
DRIVER_ID_BASE = 5000
STATUSES = ["OPERATIONAL", "MAINTENANCE", "RETIRED"]

# Fixed tenant tree shared with J2 (decision 007 §5): (path, org_unit_type, organization_id)
TENANTS = [
    ("vn", None, None),
    ("vn.xanh_ha_noi", "REGION", 11),
    ("vn.xanh_ha_noi.cau_giay", "BRANCH", 11),
    ("vn.xanh_ha_noi.long_bien", "BRANCH", 11),
    ("vn.gsm_sai_gon", "REGION", 12),
    ("vn.gsm_sai_gon.quan_1", "BRANCH", 12),
    ("vn.gsm_sai_gon.quan_7", "BRANCH", 12),
]
REGIONS = [t[0] for t in TENANTS if t[1] == "REGION"]
BRANCHES = [t[0] for t in TENANTS if t[1] == "BRANCH"]
ORG_OF = {t[0]: t[2] for t in TENANTS}


def children(path):
    return [p for p in BRANCHES if p.startswith(path + ".")]


def is_under(path, scope):
    """ltree `path <@ scope`: the scope itself or any descendant (not a LIKE prefix)."""
    return path == scope or path.startswith(scope + ".")


def branch_path_of(path):
    """Nearest ancestor-or-self with org_unit_type BRANCH; None when the node is above any branch."""
    return next((b for b in BRANCHES if is_under(path, b)), None)


def day_start(d):
    return datetime.combine(START_DATE + timedelta(days=d), datetime.min.time(), VN_TZ)


# --------------------------------------------------------------------------- simulate
def simulate(seed, days, n_vehicles, n_new, n_deleted, n_recreated, n_long_unassigned, n_moves,
             p_status, p_repair, p_unassign, p_assign, p_flap, dup_rate, bad_status_rate):
    rng = random.Random(seed)
    vids = [VEHICLE_ID_BASE + i for i in range(1, n_vehicles + 1)]
    initial, late_new = vids[:n_vehicles - n_new], vids[n_vehicles - n_new:]

    # Forced scenarios on disjoint vehicles, so every case is guaranteed to exist.
    picked = rng.sample(initial, n_deleted + n_long_unassigned + n_moves)
    deleted = picked[:n_deleted]
    long_unassigned = picked[n_deleted:n_deleted + n_long_unassigned]
    movers = picked[n_deleted + n_long_unassigned:]

    create_day = {v: 0 for v in initial} | {v: rng.randint(1, days - 2) for v in late_new}
    delete_day = {v: rng.randint(3, days - 6) for v in deleted}
    recreate_day = {v: delete_day[v] + rng.randint(2, 4) for v in deleted[:n_recreated]}
    lu_window = {}
    for v in long_unassigned:
        start = rng.randint(1, days - 13)
        lu_window[v] = range(start, start + rng.randint(9, 12))   # >= 9 days without driver
    move_day = {v: rng.randint(5, days - 3) for v in movers}

    state, seq, events = {}, {}, []

    def new_state(v):
        home = rng.choice(REGIONS) if v in movers else rng.choice(BRANCHES + REGIONS)
        return {"tenant_path": home, "status": "OPERATIONAL",
                "driver_id": DRIVER_ID_BASE + rng.randint(1, 400) if rng.random() < 0.8 else None}

    def emit(v, when, deleted_at=None, status=None):
        seq[v] = seq.get(v, 0) + 1
        s = state[v]
        events.append({
            "event_id": str(uuid5(NS_J1, f"veh-s{seed}-{v}-{seq[v]}")),
            "occurred_at": when.isoformat(),
            "event_type": "vehicle.state.changed",
            "tenant_path": s["tenant_path"],
            "payload": {
                "vehicle_id": v, "vin": f"RLLV{v:013d}", "license_plate": f"30A-{v:05d}",
                "model_code": "VF_E34" if v % 2 else "VF_5", "organization_id": ORG_OF[s["tenant_path"]],
                "status": status or s["status"], "status_reason": None, "lock_state": "UNLOCKED",
                "sync_status": "LINKED", "driver_id": s["driver_id"],
                "deleted_at": deleted_at.isoformat() if deleted_at else None,
            },
        })

    def random_times(d, k):
        secs = sorted(rng.sample(range(60, 86_340), k))
        return [day_start(d) + timedelta(seconds=s) for s in secs]

    for d in range(days):
        for v in vids:
            if create_day[v] == d or recreate_day.get(v) == d:
                state[v] = new_state(v)
                emit(v, random_times(d, 1)[0])
                continue
            if v not in state:
                continue
            if delete_day.get(v) == d:
                t = random_times(d, 1)[0]
                emit(v, t, deleted_at=t)
                del state[v]
                continue

            s, before = state[v], dict(state[v])
            # Maintenance is short (p_repair/day back to service), breakdowns are rare (p_status/day).
            p_change = p_repair if s["status"] == "MAINTENANCE" else p_status
            if s["status"] != "RETIRED" and rng.random() < p_change:
                others = [x for x in STATUSES if x != s["status"]]
                s["status"] = rng.choices(others, weights=[0.95 if x != "RETIRED" else 0.05 for x in others])[0]
            if v in lu_window and d in lu_window[v]:
                s["driver_id"] = None
            elif v in lu_window and d == lu_window[v].stop:
                s["driver_id"] = DRIVER_ID_BASE + rng.randint(1, 400)
            elif s["driver_id"] and rng.random() < p_unassign:
                s["driver_id"] = None
            elif not s["driver_id"] and rng.random() < p_assign:
                s["driver_id"] = DRIVER_ID_BASE + rng.randint(1, 400)
            if move_day.get(v) == d:
                s["tenant_path"] = rng.choice(children(s["tenant_path"]))   # move to a child tenant

            flap = rng.random() < p_flap
            if s != before or flap:
                times = random_times(d, 2)
                if flap:   # intermediate state earlier the same day: only the LAST event counts
                    emit(v, times[0], status="MAINTENANCE" if s["status"] != "MAINTENANCE" else "OPERATIONAL")
                emit(v, times[1])

    # Traps that must not change the numbers: exact duplicates and unknown status values.
    extras = [dict(e) for e in rng.sample(events, int(len(events) * dup_rate))]
    for i in range(int(len(events) * bad_status_rate)):
        bad = json.loads(json.dumps(rng.choice(events)))
        bad["event_id"] = str(uuid5(NS_J1, f"bad-s{seed}-{i}"))
        bad["payload"]["status"] = "SCRAPPED"
        extras.append(bad)
    return events + extras


# ----------------------------------------------------------------------- ground truth
def ground_truth(events, days):
    """Decision 006 §4, computed from the event list alone."""
    unique = {}
    for e in events:
        unique.setdefault(e["event_id"], e)                     # ingest: ON CONFLICT DO NOTHING
    by_vehicle = {}
    for e in unique.values():
        if e["payload"]["status"] in STATUSES:                  # unknown status = rejected event
            by_vehicle.setdefault(e["payload"]["vehicle_id"], []).append(e)
    for evs in by_vehicle.values():                             # tie on occurred_at: larger event_id wins
        evs.sort(key=lambda e: (datetime.fromisoformat(e["occurred_at"]), e["event_id"]))

    snapshots = []
    for d in range(days):
        start, end = day_start(d), day_start(d + 1)
        prev = snapshots[-1] if snapshots else None
        snap = {}
        for vid, evs in by_vehicle.items():
            last = None
            for e in evs:
                if datetime.fromisoformat(e["occurred_at"]) < end:
                    last = e
            if last is None:
                continue
            p = last["payload"]
            if p["deleted_at"] and datetime.fromisoformat(p["deleted_at"]) < start:
                continue                                          # deleted before day D: gone
            before = prev.get(vid) if prev else None
            if p["driver_id"] is not None:
                unassigned_days = 0
            elif before and before["driver_id"] is None:
                unassigned_days = before["unassigned_days"] + 1
            else:
                unassigned_days = 0                               # first day of the streak
            snap[vid] = {
                "vehicle_id": vid, "tenant_path": last["tenant_path"], "status": p["status"],
                "organization_id": p["organization_id"],
                "driver_id": p["driver_id"], "unassigned_days": unassigned_days,
                "is_new": prev is not None and vid not in prev,
                "status_changed": before is not None and before["status"] != p["status"],
            }
        snapshots.append(snap)

    def members(d, scope):
        return {v for v, r in snapshots[d].items() if is_under(r["tenant_path"], scope)}

    rollup = []
    for d in range(days):
        for scope, _, _ in TENANTS:                               # one row per node, even with 0 vehicles
            rows = [snapshots[d][v] for v in members(d, scope)]
            cur = members(d, scope)
            d1 = members(d - 1, scope) if d >= 1 else None
            d7 = members(d - 7, scope) if d >= 7 else None
            unassigned = [r for r in rows if r["driver_id"] is None]
            rollup.append({
                "snapshot_date": (START_DATE + timedelta(days=d)).isoformat(), "scope_path": scope,
                "total_vehicles": len(rows),
                "operational_count": sum(r["status"] == "OPERATIONAL" for r in rows),
                "maintenance_count": sum(r["status"] == "MAINTENANCE" for r in rows),
                "retired_count": sum(r["status"] == "RETIRED" for r in rows),
                "assigned_count": len(rows) - len(unassigned),
                "unassigned_count": len(unassigned),
                "unassigned_over_7d": sum(r["unassigned_days"] > 7 for r in unassigned),
                "added_1d": len(cur - d1) if d1 is not None else None,
                "removed_1d": len(d1 - cur) if d1 is not None else None,
                "added_7d": len(cur - d7) if d7 is not None else None,
                "removed_7d": len(d7 - cur) if d7 is not None else None,
            })
    return snapshots, rollup


def scenario_summary(snapshots):
    """Proof, read back from the snapshots, that every required case really happened."""
    s = {"new": [], "removed": [], "tenant_changed": [], "unassigned_over_7d_vehicles": set(), "status_changed": 0}
    for d in range(1, len(snapshots)):
        day = (START_DATE + timedelta(days=d)).isoformat()
        prev, cur = snapshots[d - 1], snapshots[d]
        s["new"] += [[v, day] for v in sorted(cur.keys() - prev.keys())]
        s["removed"] += [[v, day] for v in sorted(prev.keys() - cur.keys())]
        s["tenant_changed"] += [[v, day, prev[v]["tenant_path"], cur[v]["tenant_path"]]
                                for v in sorted(cur.keys() & prev.keys())
                                if prev[v]["tenant_path"] != cur[v]["tenant_path"]]
        s["status_changed"] += sum(r["status_changed"] for r in cur.values())
    for snap in snapshots:
        s["unassigned_over_7d_vehicles"] |= {v for v, r in snap.items() if r["unassigned_days"] > 7}
    s["unassigned_over_7d_vehicles"] = sorted(s["unassigned_over_7d_vehicles"])
    s["recreated"] = sorted({v for v, _ in s["new"]} & {v for v, _ in s["removed"]})
    return s


def write_ground_truth(path, meta, summary, rollup):
    # One rollup row per line: readable in a diff, still valid JSON.
    with open(path, "w") as f:
        f.write('{\n"metadata": ' + json.dumps(meta, sort_keys=True) + ',\n')
        f.write('"scenarios": ' + json.dumps(summary, sort_keys=True) + ',\n')
        f.write('"fleet_daily_rollup": [\n')
        f.write(",\n".join(json.dumps(r, sort_keys=True) for r in rollup))
        f.write("\n]\n}\n")


def write_snapshots(path, snapshots, only_dates=None):
    """One CSV row per (day, vehicle): the answer for rpt.vehicle_daily_snapshot.

    New columns are appended at the end so readers indexing the first 8 columns keep working.
    Empty cell = NULL.
    """
    keep = set(only_dates.split(",")) if only_dates else None

    def cell(value):
        return "" if value is None else str(value).lower() if isinstance(value, bool) else str(value)

    with open(path, "w") as f:
        f.write("snapshot_date,vehicle_id,tenant_path,status,driver_id,unassigned_days,is_new,status_changed,"
                "branch_path,has_active_driver,organization_id\n")
        for d, snap in enumerate(snapshots):
            day = (START_DATE + timedelta(days=d)).isoformat()
            if keep and day not in keep:
                continue
            for r in sorted(snap.values(), key=lambda r: r["vehicle_id"]):
                f.write(",".join(cell(v) for v in (
                    day, r["vehicle_id"], r["tenant_path"], r["status"], r["driver_id"], r["unassigned_days"],
                    r["is_new"], r["status_changed"], branch_path_of(r["tenant_path"]),
                    r["driver_id"] is not None, r["organization_id"])) + "\n")


def build_parser():
    p = argparse.ArgumentParser(description="J1 fleet events + ground truth")
    p.add_argument("--seed", type=int, default=42)
    p.add_argument("--days", type=int, default=30)
    p.add_argument("--vehicles", type=int, default=200)
    p.add_argument("--new", type=int, default=20, help="vehicles created mid-period")
    p.add_argument("--deleted", type=int, default=10, help="vehicles deleted mid-period")
    p.add_argument("--recreated", type=int, default=3, help="deleted vehicles re-created with the same id")
    p.add_argument("--long-unassigned", type=int, default=8, help="vehicles kept without driver >= 9 days")
    p.add_argument("--moves", type=int, default=6, help="vehicles moved to a child tenant")
    p.add_argument("--p-status", type=float, default=0.04)
    p.add_argument("--p-repair", type=float, default=0.25, help="MAINTENANCE -> back to service, per day")
    p.add_argument("--p-unassign", type=float, default=0.05)
    p.add_argument("--p-assign", type=float, default=0.30)
    p.add_argument("--p-flap", type=float, default=0.01, help="two status events the same day")
    p.add_argument("--dup-rate", type=float, default=0.02, help="re-sent events with the same event_id")
    p.add_argument("--bad-status-rate", type=float, default=0.0, help="events with an unknown status")
    p.add_argument("--output", default="client-generator/ground_truth_fleet.json")
    p.add_argument("--snapshot-truth", default="client-generator/ground_truth_vehicle_snapshot.csv",
                   help="all 30 days of vehicle snapshots (answer for rpt.vehicle_daily_snapshot)")
    p.add_argument("--events-out", help="optional: write the event stream as JSON lines")
    p.add_argument("--snapshots-out", help="optional: write vehicle snapshots as CSV (golden test fixture)")
    p.add_argument("--snapshot-dates", help="comma-separated YYYY-MM-DD to keep in --snapshots-out (default: all)")
    return p


def generate_events(args):
    return simulate(args.seed, args.days, args.vehicles, args.new, args.deleted, args.recreated,
                    args.long_unassigned, args.moves, args.p_status, args.p_repair, args.p_unassign, args.p_assign,
                    args.p_flap, args.dup_rate, args.bad_status_rate)


def main():
    args = build_parser().parse_args()
    events = generate_events(args)
    snapshots, rollup = ground_truth(events, args.days)
    meta = {k: v for k, v in vars(args).items()
            if k not in ("output", "snapshot_truth", "events_out", "snapshots_out", "snapshot_dates")}
    meta |= {"start_date": START_DATE.isoformat(),
             "end_date": (START_DATE + timedelta(days=args.days - 1)).isoformat(),
             "timezone": "+07:00", "tenants": [t[0] for t in TENANTS],
             "events_sent": len(events), "events_unique": len({e["event_id"] for e in events})}
    write_ground_truth(args.output, meta, scenario_summary(snapshots), rollup)
    write_snapshots(args.snapshot_truth, snapshots)
    if args.events_out:
        with open(args.events_out, "w") as f:
            f.writelines(json.dumps(e, sort_keys=True) + "\n" for e in events)
    if args.snapshots_out:
        write_snapshots(args.snapshots_out, snapshots, args.snapshot_dates)
    print(f"[+] {args.output}: {len(rollup)} rollup rows, {meta['events_sent']} events "
          f"({meta['events_unique']} unique)")


if __name__ == "__main__":
    main()
