"""Append a reproducible SYNTHETIC demo to the existing local stack; never reset it."""
import argparse
from concurrent.futures import ThreadPoolExecutor
from datetime import date, timedelta
import hashlib
import json
import os
from pathlib import Path
import subprocess
import urllib.request
import uuid


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--today', required=True, type=date.fromisoformat, help='Reference date in Asia/Ho_Chi_Minh')
    args = parser.parse_args()
    root = Path(__file__).resolve().parents[1]
    first, last = args.today-timedelta(days=7), args.today-timedelta(days=1)
    marker = 'j2-dashboard-v3'
    artifact = root/'build'/f'local-dashboard-demo-{args.today}'
    artifact.mkdir(parents=True, exist_ok=True)

    def run(command, **kwargs):
        return subprocess.run(command, check=True, **kwargs)
    def inspect(name):
        return json.loads(run(['docker','inspect',name],capture_output=True,text=True).stdout)[0]
    db, app = inspect('b2b-postgres'), inspect('b2b-portal-app')
    cfg = dict(v.split('=',1) for v in db['Config']['Env'] if '=' in v)
    psql = ['docker','exec','-i','b2b-postgres','psql','-X','-v','ON_ERROR_STOP=1',
            '-U',cfg['POSTGRES_USER'],'-d',cfg['POSTGRES_DB']]
    def query(sql):
        try:
            return run(psql+['-At','-c',sql],capture_output=True,text=True).stdout.strip()
        except subprocess.CalledProcessError as error:
            raise RuntimeError(error.stderr) from None
    # No historical day will be rebuilt, even on a rerun.
    built = date.fromisoformat(query('SELECT max(snapshot_date) FROM rpt.telemetry_daily_rollup'))
    build_from = max(first, built+timedelta(days=1))
    def preserved():
        tables = [('ops.request_log',f"NOT (coalesce(correlation_id,'')='j2-uat-request-demo-v2' AND occurred_at >= '{first}T00:00:00+07' AND occurred_at < '{args.today}T00:00:00+07')"),
                  ('ops.error_case',f"component <> '{marker}'"),
                  ('ops.ingest_event',f"coalesce(payload->>'demo_marker','') <> '{marker}'")]
        tables += [(f'rpt.{t}',f"snapshot_date <= '{first}'") for t in
                   ['vehicle_daily_snapshot','fleet_daily_rollup','telemetry_daily_snapshot','telemetry_daily_rollup']]
        return {table:query(f"SELECT count(*) || ':' || coalesce(md5(string_agg(md5(to_jsonb(t)::text),'' ORDER BY md5(to_jsonb(t)::text))), '') FROM {table} t WHERE {where}") for table,where in tables}
    before = preserved()
    (artifact/'preserved-before.json').write_text(json.dumps(before,indent=2))
    backup = artifact/'before.dump'
    if not backup.exists():
        partial = artifact/'before.dump.partial'
        with partial.open('wb') as output:
            os.chmod(partial,0o600)
            run(['docker','exec','b2b-postgres','pg_dump','-U',cfg['POSTGRES_USER'],'-d',cfg['POSTGRES_DB'],'-Fc'],stdout=output)
        partial.replace(backup)
    print('Backup saved; app, database and Grafana remain running.',flush=True)

    # Existing v2 varies volume, error rates and latency deterministically by node/day/hour.
    requests = run(psql+['-v',f'from_date={first}','-v',f'to_date={last}','-v','scope_path=vn','-v','replace_v1=0'],
                   input=(root/'bench/seed_request_log_demo_v2.sql').read_text(),capture_output=True,text=True)
    (artifact/'requests.log').write_text(requests.stdout)
    query(f"""WITH samples AS (
        SELECT d::date AS day,t.tenant_path,n,md5('{marker}|'||d::date||'|'||t.tenant_path::text||'|'||n) AS key
        FROM generate_series('{first}'::date,'{last}','1 day') d CROSS JOIN rpt.dim_tenant t
        CROSS JOIN generate_series(0,11) n WHERE nlevel(t.tenant_path)=3
    ), cases AS (
        SELECT *, (ARRAY['NEW','NEW','NEW','ACKNOWLEDGED','ACKNOWLEDGED','IN_PROGRESS',
            'IN_PROGRESS','IN_PROGRESS','RESOLVED','RESOLVED','WONT_FIX','REOPENED'])[n+1] AS state,
            (ARRAY['P1','P2','P3'])[1+(n+extract(day FROM day)::int)%3] AS priority FROM samples
    ) INSERT INTO ops.error_case(id,fingerprint,source,component,error_category,error_code,title,detail,
        severity,occurrence_count,status,tenant_path,first_seen_at,last_seen_at,assigned_at,assignee_user_id,
        due_at,resolved_at,resolved_by,resolution_note)
    SELECT 'demo-v3-'||key,key,(ARRAY['VEHICLE_COMMAND','EXPORT_JOB','AUDIT_LOG'])[1+n%3],'{marker}',
        'INFRA','SYNTHETIC_'||n,'[SYNTHETIC DEMO] '||state||' / '||priority,
        'Synthetic initial-state fixture; not real operational incidents or lifecycle evidence.',priority,
        20+(('x'||substr(key,1,4))::bit(16)::int % 380),state,tenant_path,
        (day+time '08:00') AT TIME ZONE 'Asia/Ho_Chi_Minh',
        (day+time '18:00'+n*interval '4 minutes') AT TIME ZONE 'Asia/Ho_Chi_Minh',
        CASE WHEN state<>'NEW' THEN (day+time '10:00') AT TIME ZONE 'Asia/Ho_Chi_Minh' END,
        CASE WHEN state<>'NEW' THEN 'synthetic-oncall' END,
        (day+1+time '12:00') AT TIME ZONE 'Asia/Ho_Chi_Minh',
        CASE WHEN state IN ('RESOLVED','WONT_FIX') THEN (day+time '20:00') AT TIME ZONE 'Asia/Ho_Chi_Minh' END,
        CASE WHEN state IN ('RESOLVED','WONT_FIX') THEN 'synthetic-oncall' END,
        CASE WHEN state IN ('RESOLVED','WONT_FIX') THEN 'SYNTHETIC demo initial state' END
    FROM cases ON CONFLICT (id) DO NOTHING""")

    vehicles = json.loads(query(f"SELECT json_agg(v) FROM (SELECT vehicle_id,owning_tenant_path::text AS scope FROM rpt.vehicle_daily_snapshot WHERE snapshot_date=(SELECT max(snapshot_date) FROM rpt.vehicle_daily_snapshot WHERE snapshot_date<='{first}')) v"))
    assert vehicles, 'Need an existing Fleet snapshot; do not invent the denominator'
    opener = urllib.request.build_opener(urllib.request.ProxyHandler({}))
    def uniform(key):
        return int(hashlib.sha256(key.encode()).hexdigest()[:8],16)/2**32
    events = []
    for offset in range(7):
        day = first+timedelta(days=offset)
        if day <= min(built,first): continue  # Preserve existing boundary reports and raw telemetry.
        for v in vehicles:
            key = f'{marker}|{day}|{v["vehicle_id"]}'
            incident = offset==3 and 'gsm_sai_gon' in v['scope']
            if uniform(key+'report') < (0.35 if incident else 0.04+0.015*offset): continue
            soh = round(87+8*uniform(key+'soh')-offset*.35,2)
            if uniform(key+'low') < .08: soh=round(72+7*uniform(key+'low-soh'),2)
            temp = round(31+15*uniform(key+'temp'),2)
            if uniform(key+'hot') < (.15 if incident else .035): temp=round(56+5*uniform(key+'hot-temp'),2)
            events.append({'event_id':str(uuid.uuid5(uuid.NAMESPACE_URL,key)),'event_type':'telemetry.ping',
                'occurred_at':f'{day}T17:30:00+07:00','tenant_path':v['scope'],
                'payload':{'vehicle_id':v['vehicle_id'],'measurement_date':str(day),'odometer':25000+offset*70,
                    'soh':soh,'cell_temp_max':temp,'data_status':'COMPLETE','demo_marker':marker,
                    'synthetic':True}})
    def send(event):
        request=urllib.request.Request('http://127.0.0.1:8080/api/v1/events',
            data=json.dumps(event).encode(),headers={'Content-Type':'application/json'})
        with opener.open(request,timeout=30) as response:
            assert response.status==200
            return json.load(response)
    with ThreadPoolExecutor(max_workers=4) as executor:
        results=list(executor.map(send,events))
    print(f'{len(results)} marked telemetry events acknowledged; new closed days only.',flush=True)
    if build_from <= last:
        env=dict(os.environ,DB_HOST='b2b-postgres',DB_PORT='5432',DB_NAME=cfg['POSTGRES_DB'],
                 DB_USER=cfg['POSTGRES_USER'],DB_PASSWORD=cfg['POSTGRES_PASSWORD'],SPRING_FLYWAY_ENABLED='false',
                 JOBS_RUN_FROM=str(build_from),JOBS_RUN_TO=str(last),JOBS_RUN_EXIT='true',
                 JOBS_SCHEDULER_ENABLED='false',JOBS_REPLAY_ENABLED='false',ALERTS_EVALUATION_ENABLED='false',REPORT_CACHE_ENABLED='false')
        command=['docker','run','--rm','--name','j2-local-demo-v3-jobs','--network',next(iter(db['NetworkSettings']['Networks']))]
        for key in ['DB_HOST','DB_PORT','DB_NAME','DB_USER','DB_PASSWORD','SPRING_FLYWAY_ENABLED',
                    'JOBS_RUN_FROM','JOBS_RUN_TO','JOBS_RUN_EXIT','JOBS_SCHEDULER_ENABLED','JOBS_REPLAY_ENABLED',
                    'ALERTS_EVALUATION_ENABLED','REPORT_CACHE_ENABLED']: command+=['--env',key]
        command += [app['Image'],'--spring.main.web-application-type=none']
        with (artifact/'jobs.log').open('w') as output:
            run(command,env=env,stdout=output,stderr=subprocess.STDOUT)
    after=preserved()
    assert before==after, 'Existing data changed; inspect backup and hashes before continuing'
    summary={'window':[str(first),str(last)],'telemetry_events_acknowledged':len(results),
             'original_data_preserved':True,'artifact_dir':str(artifact)}
    (artifact/'result.json').write_text(json.dumps(summary,indent=2))
    print(json.dumps(summary),flush=True)


if __name__ == '__main__':
    main()
