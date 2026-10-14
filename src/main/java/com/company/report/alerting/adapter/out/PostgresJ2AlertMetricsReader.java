package com.company.report.alerting.adapter.out;

import com.company.report.alerting.application.port.J2AlertMetricsReader;
import com.company.report.alerting.domain.*;
import com.company.report.access.domain.ScopeFilter;
import com.company.report.requestreport.adapter.out.PostgresRequestReportQueryAdapter;
import com.company.report.requestreport.domain.RequestReportQuery;
import com.company.report.telemetry.adapter.out.PostgresTelemetryDayQueryAdapter;
import com.company.report.telemetry.domain.TelemetryDayQuery;
import com.company.report.shared.ScopePath;
import java.nio.charset.StandardCharsets;
import com.company.report.shared.adapter.out.PostgresDatasetVersionReader;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;
import java.time.*;
import java.sql.Timestamp;
import java.util.*;

/** Operator-only internal reader: all SQL is bounded and scoped before aggregation. No public alert API. */
public class PostgresJ2AlertMetricsReader implements J2AlertMetricsReader {
    private static final ZoneId ZONE=ZoneId.of("Asia/Ho_Chi_Minh");
    private final JdbcTemplate jdbc;
    private final TransactionTemplate tx;
    public PostgresJ2AlertMetricsReader(JdbcTemplate jdbc) {
        this.jdbc=jdbc;tx=new TransactionTemplate(new DataSourceTransactionManager(jdbc.getDataSource()));
        tx.setReadOnly(true);tx.setIsolationLevel(TransactionDefinition.ISOLATION_REPEATABLE_READ);tx.setTimeout(60);
    }
    private static String encode(String value) {
        return Base64.getUrlEncoder().withoutPadding().encodeToString(value.getBytes(StandardCharsets.UTF_8));
    }
    public List<Sample> read(LocalDate from,LocalDate to,Instant now) {
        return tx.execute(ignored->{
            jdbc.execute("SET LOCAL statement_timeout='5s'");
            var rows=new ArrayList<Sample>();
            var requests=new PostgresRequestReportQueryAdapter(jdbc,5);
            var telemetry=new PostgresTelemetryDayQueryAdapter(jdbc,5);
            var versions=new PostgresDatasetVersionReader(jdbc);
            // Ancestors give country/tenant rollups; the full scope remains part of each dedup key.
            var scopes=jdbc.queryForList("""
                SELECT DISTINCT subpath(path,0,n)::text FROM (
                  SELECT owning_tenant_path path FROM rpt.vehicle_daily_snapshot WHERE snapshot_date BETWEEN ? AND ?
                  UNION SELECT tenant_path FROM ops.request_log WHERE occurred_at>=? AND occurred_at<?
                  UNION SELECT split_part(scope_key,':request:',1)::ltree FROM ops.alert_observation
                    WHERE rule_id IN ('R1_REQUEST_ERROR_RATE','R2_REQUEST_P95') AND observed_at>? AND observed_at<=?
                ) paths CROSS JOIN LATERAL generate_series(1,nlevel(path)) n ORDER BY 1 LIMIT 1001
                """,String.class,from,to,Timestamp.from(from.atStartOfDay(ZONE).toInstant()),Timestamp.from(to.plusDays(1).atStartOfDay(ZONE).toInstant()),
                Timestamp.from(from.atStartOfDay(ZONE).toInstant()),Timestamp.from(to.plusDays(1).atStartOfDay(ZONE).toInstant()));
            if(scopes.size()>1000) throw new IllegalStateException("alert scope cap exceeded; narrow replay window");
            Instant end=to.plusDays(1).atStartOfDay(ZONE).toInstant();
            Instant complete=now.truncatedTo(java.time.temporal.ChronoUnit.HOURS);
            if(end.isAfter(complete)) end=complete;
            Instant start=from.atStartOfDay(ZONE).toInstant();
            for(String path:scopes) {
                var scope=new ScopeFilter(ScopePath.parse(path),true);
                if(start.isBefore(end)) {
                    var hourly=requests.hourly(new RequestReportQuery(start,end,scope,null,null),1001);
                    if(hourly.size()>1000) throw new IllegalStateException("alert request cap exceeded; narrow replay window");
                    var seen=new HashSet<String>();
                    for(var h:hourly) {
                        String key=path+":request:"+encode(h.component())+":"+encode(h.routeTemplate());
                        seen.add(key+"@"+h.bucketHour().plusSeconds(3600));
                        Instant at=h.bucketHour().plusSeconds(3600);
                        rows.add(new Sample(J2AlertRule.R1_REQUEST_ERROR_RATE,key,at,J2AlertConditions.errorRate(h.totalRequests(),h.errorCount()),
                                "requests="+h.totalRequests()+" errors="+h.errorCount()));
                        rows.add(new Sample(J2AlertRule.R2_REQUEST_P95,key,at,J2AlertConditions.latency(h.totalRequests(),h.p95DurationMs()),
                                "requests="+h.totalRequests()+" p95_ms="+h.p95DurationMs()));
                    }
                    // A correction may delete the last request of a previously judged bucket.
                    // Replace that historical judgement with ABSENT rather than leaving a phantom breach.
                    var history=jdbc.query("SELECT rule_id,scope_key,observed_at FROM ops.alert_observation "
                            +"WHERE rule_id IN ('R1_REQUEST_ERROR_RATE','R2_REQUEST_P95') AND scope_key LIKE ? "
                            +"AND split_part(scope_key,':request:',1)=? AND observed_at>? AND observed_at<=? ORDER BY observed_at LIMIT 20001",
                            (rs,i)->new Sample(J2AlertRule.valueOf(rs.getString(1)),rs.getString(2),rs.getTimestamp(3).toInstant(),Signal.ABSENT,"bucket empty after correction"),
                            path+":request:%",path,Timestamp.from(start),Timestamp.from(end));
                    if(history.size()>20000) throw new IllegalStateException("alert history cap exceeded; narrow replay window");
                    for(var old:history) {
                        if(!seen.contains(old.scopeKey()+"@"+old.at())) rows.add(old);
                    }
                }
                for(LocalDate day=from;!day.isAfter(to) && day.isBefore(now.atZone(ZONE).toLocalDate());day=day.plusDays(1)) {
                    var fleet=versions.current("fleet_vehicle_snapshot",day,day);
                    var telem=versions.current("telemetry_daily_snapshot",day,day);
                    boolean built=fleet.revision()>0 && telem.revision()>0 && !fleet.rebuilding() && !telem.rebuilding();
                    var d=telemetry.daily(new TelemetryDayQuery(day,scope));
                    rows.add(new Sample(J2AlertRule.T1_TELEMETRY_MISSING,path,day.plusDays(1).atStartOfDay(ZONE).toInstant(),
                            J2AlertConditions.missing(d.vehiclesTotal(),d.vehiclesMissing(),built),
                            "vehicles="+d.vehiclesTotal()+" missing="+d.vehiclesMissing()+" built="+built));
                }
            }
            if(rows.size()>100000) throw new IllegalStateException("alert observation cap exceeded");
            return List.copyOf(rows);
        });
    }
    @Override public List<Sample> readCases(Instant now) {
        return tx.execute(ignored->{
            jdbc.execute("SET LOCAL statement_timeout='5s'");
            Instant tick=now.truncatedTo(java.time.temporal.ChronoUnit.HOURS);
            // Include closed cases so a resolved/reclassified case closes its prior alert on the next tick.
            var rows=jdbc.query("""
                SELECT c.id, c.status NOT IN ('RESOLVED','WONT_FIX') AND c.severity='P1' active,
                       c.due_at < ? past_due
                FROM ops.error_case c WHERE c.severity='P1' OR EXISTS (
                  SELECT 1 FROM ops.alert a WHERE a.rule_id='C1_P1_CASE_OVERDUE'
                    AND a.scope_key='case:'||c.id AND a.status='OPEN')
                ORDER BY c.id LIMIT 10001
                """,(rs,i)->new Sample(J2AlertRule.C1_P1_CASE_OVERDUE,"case:"+rs.getString(1),tick,
                    J2AlertConditions.overdue(rs.getBoolean(2),rs.getBoolean(3)),"case_id="+rs.getString(1)),Timestamp.from(now));
            if(rows.stream().filter(s->s.rule()==J2AlertRule.C1_P1_CASE_OVERDUE).count()>10000)
                throw new IllegalStateException("alert case cap exceeded");
            return List.copyOf(rows);
        });
    }

}
