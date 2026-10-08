#!/usr/bin/env python3
"""Back up local demo data, add missing telemetry events, rebuild and reconcile."""
import argparse
import json
import os
from pathlib import Path
import subprocess
import tempfile
import client_generator as client


def run(command, **kwargs):
    return subprocess.run(command, check=True, **kwargs)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--database-container", default="b2b-postgres")
    parser.add_argument("--url", default="http://localhost:8080/api/v1/events")
    parser.add_argument("--job-image", required=True, help="runtime image built from current bootJar")
    parser.add_argument("--seed", type=int, default=42)
    args = parser.parse_args()
    info = json.loads(run(["docker", "inspect", args.database_container], capture_output=True, text=True).stdout)[0]
    config = dict(item.split("=",1) for item in info["Config"]["Env"] if "=" in item)
    database = config.get("POSTGRES_DB",config["POSTGRES_USER"])
    user = config["POSTGRES_USER"]
    networks = list(info["NetworkSettings"]["Networks"])
    if len(networks) != 1:
        raise SystemExit("Expected exactly one database network; select an isolated demo container")
    psql = ["docker","exec","-i",args.database_container,"psql","-U",user,"-d",database,"-At","-v","ON_ERROR_STOP=1"]
    def source_hashes():
        rows = run(psql + ["-c","SELECT event_id,md5(to_jsonb(e)::text) FROM ops.ingest_event e WHERE event_type='telemetry.ping'"],capture_output=True,text=True).stdout.splitlines()
        return dict(row.split("|",1) for row in rows)

    backup_dir = Path(tempfile.mkdtemp(prefix="b2b-telemetry-backup-"))
    backup = backup_dir / "before.dump"
    with backup.open("wb") as output:
        os.chmod(backup,0o600)
        run(["docker","exec",args.database_container,"pg_dump","-U",user,"-d",database,"-Fc"],stdout=output)
    print(f"Backup: {backup}",flush=True)
    before = source_hashes()
    events = [e for e in client.generate_dataset(args.seed,days=30)[0] if e["event_id"] not in before]
    for index,event in enumerate(events,1):
        status,_,_ = client.post_event_with_retry(args.url,event)
        if status != 200:
            raise SystemExit(f"Telemetry delivery failed (HTTP {status}); reports were not rebuilt. Retry preserves existing events.")
        if index % 250 == 0:
            print(f"Acknowledged {index}/{len(events)} missing telemetry events",flush=True)
    print(f"Added {len(events)} missing telemetry events; kept {len(before)} existing events",flush=True)
    env = dict(os.environ,DB_HOST=args.database_container,DB_PORT="5432",DB_NAME=database,DB_USER=user,
               DB_PASSWORD=config["POSTGRES_PASSWORD"],SPRING_FLYWAY_ENABLED="true",
               JOBS_RUN_FROM="2026-08-24",JOBS_RUN_TO="2026-09-22",JOBS_RUN_EXIT="true",
               JOBS_SCHEDULER_ENABLED="false",JOBS_REPLAY_ENABLED="false")
    command = ["docker","run","--rm","--network",networks[0]]
    for key in ("DB_HOST","DB_PORT","DB_NAME","DB_USER","DB_PASSWORD","SPRING_FLYWAY_ENABLED",
                "JOBS_RUN_FROM","JOBS_RUN_TO","JOBS_RUN_EXIT","JOBS_SCHEDULER_ENABLED","JOBS_REPLAY_ENABLED"):
        command += ["--env",key]
    command += [args.job_image,"--spring.main.web-application-type=none"]
    with (backup_dir / "rebuild.log").open("w") as output:
        try:
            run(command,env=env,stdout=output,stderr=subprocess.STDOUT)
        except subprocess.CalledProcessError:
            raise SystemExit(f"Rebuild failed; inspect {backup_dir / 'rebuild.log'} before retrying")
    after = source_hashes()
    if any(after.get(event_id) != digest for event_id,digest in before.items()):
        raise SystemExit("Existing raw events changed; inspect the backup and rebuild log")
    sql = Path(__file__).with_name("verify_telemetry.sql").read_text()
    result = run(psql + ["-v","from_day=2026-08-24","-v","to_day=2026-09-22"],input=sql,capture_output=True,text=True).stdout
    print(result,flush=True)
    checks = dict(row.split("|",1) for row in result.splitlines())
    if len(checks) != 9 or any(int(value) != 0 for value in checks.values()):
        raise SystemExit("Reconciliation failed; inspect the backup and rebuild log")
    print("Telemetry repair and reconciliation PASS",flush=True)


if __name__ == "__main__":
    main()
