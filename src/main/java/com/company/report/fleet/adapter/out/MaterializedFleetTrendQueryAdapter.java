package com.company.report.fleet.adapter.out;

import com.company.report.access.domain.ScopeFilter;
import com.company.report.fleet.application.port.FleetDailyRollupQueryPort;
import com.company.report.fleet.domain.FleetDailyRollup;
import com.company.report.shared.ScopePath;
import com.company.report.shared.adapter.out.ReportQueryTimeout;
import com.company.report.shared.application.JobNames;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;

import java.time.LocalDate;
import java.util.List;
import java.util.Objects;

/**
 * fleet-trend from rpt.mv_fleet_trend (V23) while it is fresh, from the table otherwise; fleet-overview always
 * from the table. Fresh = no fleet_daily_rollup run is RUNNING and the last successful refresh started after
 * the last rollup run ended, so a rebuild (scheduled, replay, backfill) is never hidden behind an old view.
 */
public class MaterializedFleetTrendQueryAdapter implements FleetDailyRollupQueryPort {

    private static final String SQL_TREND = PostgresFleetDailyRollupQueryAdapter.COLUMNS + """
            FROM rpt.mv_fleet_trend
            WHERE scope_path = CAST(:scopePath AS ltree)
              AND snapshot_date BETWEEN CAST(:from AS date) AND CAST(:to AS date)
            ORDER BY snapshot_date
            """;
    private static final String SQL_FRESH = """
            SELECT NOT EXISTS (SELECT 1 FROM ops.job_run_log WHERE job_name = :rollup AND status = 'RUNNING')
               AND coalesce((SELECT max(started_at) FROM ops.job_run_log WHERE job_name = :refresh AND status = 'SUCCESS')
                            >= (SELECT max(finished_at) FROM ops.job_run_log WHERE job_name = :rollup), false)
            """;
    private static final MapSqlParameterSource JOBS = new MapSqlParameterSource()
            .addValue("rollup", JobNames.FLEET_DAILY_ROLLUP)
            .addValue("refresh", FleetTrendViewRefresher.JOB_NAME);

    private final FleetDailyRollupQueryPort table;
    private final NamedParameterJdbcTemplate jdbc;

    public MaterializedFleetTrendQueryAdapter(FleetDailyRollupQueryPort table, JdbcTemplate jdbcTemplate,
                                              int timeoutSeconds) {
        this.table = Objects.requireNonNull(table, "table must not be null");
        this.jdbc = ReportQueryTimeout.jdbc(jdbcTemplate, timeoutSeconds);
    }

    @Override
    public List<FleetDailyRollup> findByDate(LocalDate snapshotDate, ScopeFilter filter) {
        return table.findByDate(snapshotDate, filter);
    }

    @Override
    public List<FleetDailyRollup> findTrend(ScopePath scope, LocalDate from, LocalDate to) {
        if (!viewIsFresh()) {
            return table.findTrend(scope, from, to);
        }
        MapSqlParameterSource params = new MapSqlParameterSource()
                .addValue("scopePath", scope.toString())
                .addValue("from", from)
                .addValue("to", to);
        return ReportQueryTimeout.run(() -> jdbc.query(SQL_TREND, params, PostgresFleetDailyRollupQueryAdapter.MAPPER));
    }

    /** Whether the view holds every committed rollup run. */
    public boolean viewIsFresh() {
        return Boolean.TRUE.equals(ReportQueryTimeout.run(() -> jdbc.queryForObject(SQL_FRESH, JOBS, Boolean.class)));
    }
}
