package com.company.report.telemetry.adapter.out;

import com.company.report.shared.application.DatasetVersion;
import com.company.report.shared.application.port.DatasetChangeListener;
import com.company.report.shared.adapter.out.PostgresDatasetRevisionWriter;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;
import java.time.*;
import java.util.*;

/** View rows, captured source vector and view revision commit together; source writes cause raw fallback. */
public class TelemetryViewRefresher implements DatasetChangeListener {
    public static final String DATASET="mv_telemetry_vehicle";
    private final JdbcTemplate jdbc;
    private final TransactionTemplate tx;
    public TelemetryViewRefresher(JdbcTemplate jdbc) {
        this.jdbc=jdbc;tx=new TransactionTemplate(new DataSourceTransactionManager(jdbc.getDataSource()));
        tx.setIsolationLevel(TransactionDefinition.ISOLATION_REPEATABLE_READ);
        tx.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);tx.setTimeout(60);
    }
    @Override public void datasetChanged(String job,LocalDate day) {
        if(job.equals("fleet_vehicle_snapshot") || job.equals("telemetry_daily_snapshot")) refresh();
    }
    public void refresh() {
        tx.executeWithoutResult(ignored->{
            jdbc.execute("SET LOCAL statement_timeout='45s'");
            // Nonblocking advisory lock skips competing refreshes; rows/vector share the RR transaction.
            if(!Boolean.TRUE.equals(jdbc.queryForObject("SELECT pg_try_advisory_xact_lock(712527)",Boolean.class))) return;
            var sources=jdbc.query("""
                SELECT target_date,coalesce(max(revision) FILTER(WHERE dataset='fleet_vehicle_snapshot'),0) fleet,
                       coalesce(max(revision) FILTER(WHERE dataset='telemetry_daily_snapshot'),0) telemetry
                FROM ops.dataset_revision WHERE dataset IN ('fleet_vehicle_snapshot','telemetry_daily_snapshot')
                GROUP BY target_date ORDER BY target_date
                """,(rs,i)->new Source(rs.getObject(1,LocalDate.class),rs.getLong(2),rs.getLong(3)));
            jdbc.execute("REFRESH MATERIALIZED VIEW CONCURRENTLY rpt.mv_telemetry_vehicle");
            var revisions=new PostgresDatasetRevisionWriter(jdbc);
            for(var s:sources) {
                jdbc.update("""
                    INSERT INTO ops.telemetry_view_source VALUES (?,?,?) ON CONFLICT(target_date)
                    DO UPDATE SET fleet_revision=excluded.fleet_revision,telemetry_revision=excluded.telemetry_revision
                    """,s.day(),s.fleet(),s.telemetry());
                revisions.bump(DATASET,s.day());
            }
        });
    }
    private record Source(LocalDate day,long fleet,long telemetry) {}
    public DatasetVersion current(LocalDate day) {
        var result=jdbc.query("""
            SELECT r.revision,r.committed_at FROM ops.telemetry_view_source v
            JOIN ops.dataset_revision r ON r.dataset='mv_telemetry_vehicle' AND r.target_date=v.target_date
            JOIN ops.dataset_revision f ON f.dataset='fleet_vehicle_snapshot' AND f.target_date=v.target_date
            JOIN ops.dataset_revision t ON t.dataset='telemetry_daily_snapshot' AND t.target_date=v.target_date
            WHERE v.target_date=? AND v.fleet_revision=f.revision AND v.telemetry_revision=t.revision
              AND NOT EXISTS(SELECT 1 FROM ops.job_run_log l WHERE l.target_date=v.target_date
                AND l.job_name IN ('fleet_vehicle_snapshot','telemetry_daily_snapshot') AND l.status='RUNNING')
            """,(rs,i)->new DatasetVersion(0,0,null,rs.getLong(1),rs.getTimestamp(2).toInstant()),day);
        return result.isEmpty()?null:result.get(0);
    }
}
