"""Run a correction/lifecycle rehearsal against the explicitly supplied isolated test URL."""
import argparse
import json
import os
import urllib.parse
import urllib.request
import uuid
from datetime import date, datetime, timedelta
from zoneinfo import ZoneInfo


def run(args):
    if not os.environ.get("REPORT_READ_TOKEN"):
        raise ValueError("missing REPORT_READ_TOKEN")
    def request(method, path, body=None, capability=None, key=None):
        headers = {"Content-Type": "application/json"}
        if capability:
            token = os.environ.get(capability, "")
            if not token:
                raise ValueError("missing " + capability)
            headers["Authorization"] = "Bearer " + token
        if key:
            headers["Idempotency-Key"] = str(uuid.uuid5(uuid.NAMESPACE_URL, args.run_id + ":" + key))
        data = json.dumps(body).encode() if body is not None else None
        with urllib.request.urlopen(urllib.request.Request(args.url.rstrip("/") + path,
                data=data, method=method, headers=headers), timeout=90) as response:
            return json.load(response)

    def event(kind, payload, label, time="23:59:59"):
        return request("POST", "/api/v1/events", {
            "event_id": str(uuid.uuid5(uuid.NAMESPACE_URL, args.run_id + ":" + label)),
            "event_type": kind, "occurred_at": args.day + "T" + time + "+07:00",
            "tenant_path": args.scope, "payload": payload})

    def backfill(job, label):
        return request("POST", "/internal/jobs/" + job + "/backfill",
            {"from": args.day, "to": args.day}, "BACKFILL_TOKEN", label)

    def reading(soh, temperature, label):
        return event("telemetry.ping", {"vehicle_id": args.vehicle_id, "distance_km": 10,
            "soh": soh, "cell_temp_max": temperature, "measurement_date": args.day}, label)

    result = {"phase": args.phase, "run_id": args.run_id, "measurement_day": args.day, "scope": args.scope}
    if args.phase == "baseline":
        result["state"] = event("vehicle.state.changed", {"vehicle_id": args.vehicle_id,
            "vin": "DEMO-" + str(args.vehicle_id), "status": "OPERATIONAL", "sync_status": "LINKED"}, "vehicle", "08:00:00")
        result["reading"] = reading(90, 35, "baseline")
        result["job"] = backfill("pipeline", "baseline")
        result["error"] = event("ops.error", {"source": "VEHICLE_COMMAND", "component": "demo-w4",
            "error_code": args.run_id, "resource_type": "VEHICLE", "resource_id": str(args.vehicle_id), "severity": "P1"}, "error")
    elif args.phase in ("correction", "replay"):
        result["reading"] = reading(70, 60, "correction")
        result["job"] = backfill("telemetry", "correction")
        if args.phase == "replay" and not result["reading"]["is_duplicate"]:
            raise AssertionError("run correction before replay")
    elif args.phase == "lifecycle":
        cases = request("GET", "/reports/error-cases?" + urllib.parse.urlencode(
            {"component": "demo-w4", "scope_path": args.scope}), capability="REPORT_READ_TOKEN")
        selected = next(c for c in cases if c["error_code"] == args.run_id)
        result["case"] = request("PATCH", "/error-cases/" + selected["id"],
            {"status": "ACKNOWLEDGED", "assignee_user_id": "demo-oncall", "resolution_note": "Review fixture"},
            "ERROR_CASE_WRITE_TOKEN", "acknowledge")
    elif args.phase == "backfill":
        result["job"] = backfill("pipeline", "review-backfill")
    rollups = request("GET", "/reports/telemetry-overview?" + urllib.parse.urlencode(
        {"date": args.day, "scope_path": args.scope}), capability="REPORT_READ_TOKEN")
    result["kpi"] = next(r for r in rollups if r["scope_path"] == args.scope)
    return result


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--url", required=True)
    parser.add_argument("--run-id", required=True, help="Use the same unique ID for all five phases")
    parser.add_argument("--phase", choices=("baseline", "correction", "replay", "lifecycle", "backfill"), required=True)
    parser.add_argument("--day", default=(datetime.now(ZoneInfo("Asia/Ho_Chi_Minh")).date() - timedelta(days=1)).isoformat())
    parser.add_argument("--scope", default="vn.xanh_ha_noi.cau_giay")
    parser.add_argument("--vehicle-id", type=int, default=9100001)
    args = parser.parse_args()
    date.fromisoformat(args.day)
    print(json.dumps(run(args), ensure_ascii=False, indent=2))
