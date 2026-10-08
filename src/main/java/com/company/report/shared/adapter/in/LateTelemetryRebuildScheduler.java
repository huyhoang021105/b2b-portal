package com.company.report.shared.adapter.in;

import com.company.report.shared.application.port.BackfillUseCase;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import java.time.LocalDate;

/** Raw IDs acknowledged only by a successful rollup survive restarts and the snapshot/rollup gap. */
public final class LateTelemetryRebuildScheduler {
    private static final Logger log=LoggerFactory.getLogger(LateTelemetryRebuildScheduler.class);
    private final JdbcTemplate jdbc;
    private final BackfillUseCase backfill;
    public LateTelemetryRebuildScheduler(JdbcTemplate jdbc,BackfillUseCase backfill) { this.jdbc=jdbc; this.backfill=backfill; }
    @Scheduled(fixedDelayString="${jobs.telemetry.late-delay:PT30S}",initialDelayString="${jobs.telemetry.late-delay:PT30S}")
    public void rebuild() {
        var pending=jdbc.queryForList("""
            SELECT (e.occurred_at AT TIME ZONE 'Asia/Ho_Chi_Minh')::date AS day,
                md5(string_agg(e.event_id::text,',' ORDER BY e.event_id)) AS checkpoint
            FROM ops.ingest_event e WHERE e.event_type='telemetry.ping'
              AND (e.created_at AT TIME ZONE 'Asia/Ho_Chi_Minh')::date > (e.occurred_at AT TIME ZONE 'Asia/Ho_Chi_Minh')::date
              AND NOT EXISTS(SELECT 1 FROM ops.job_run_log l WHERE l.job_name='telemetry_daily_rollup'
                  AND l.status='SUCCESS' AND l.target_date=(e.occurred_at AT TIME ZONE 'Asia/Ho_Chi_Minh')::date
                  AND l.metadata->'source_events' @> jsonb_build_array(e.event_id::text))
            GROUP BY 1 ORDER BY 1 LIMIT 1
            """);
        if (pending.isEmpty()) return;
        var row=pending.get(0); LocalDate day=((java.sql.Date)row.get("day")).toLocalDate();
        try { backfill.execute(new BackfillUseCase.Command("telemetry",day,day,"late-"+day+"-"+row.get("checkpoint"),
                "late-telemetry-scheduler","late-"+day)); }
        catch (RuntimeException ex) { log.warn("late telemetry rebuild pending day={} reason={}",day,ex.getClass().getSimpleName()); }
    }
}
