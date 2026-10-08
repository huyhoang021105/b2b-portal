package com.company.report.fleet.adapter.out;

import com.company.report.access.domain.ScopeFilter;
import com.company.report.fleet.application.port.FleetDailyRollupQueryPort;
import com.company.report.fleet.domain.FleetDailyRollup;
import com.company.report.shared.ScopePath;
import com.company.report.shared.adapter.out.ReportQueryTimeout;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;

import java.time.LocalDate;
import java.util.List;
import java.util.Objects;

/**
 * Reads the stored rollup (rpt.fleet_daily_rollup, written by the fleet_daily_rollup job), so the API,
 * Grafana and J2 all read the same numbers. Native SQL, bound parameters only; the scope condition is one of
 * two fixed statements chosen by the access filter, never built from request text. Queries running longer
 * than the timeout are cancelled by the driver (QueryTimeoutException, HTTP 503).
 */
public class PostgresFleetDailyRollupQueryAdapter implements FleetDailyRollupQueryPort {

    public static final int DEFAULT_TIMEOUT_SECONDS = 5;

    // Served by the primary key (snapshot_date, scope_path) and idx_fleet_daily_rollup_scope_date (V11).
    private static final String SELECT = """
            SELECT CAST(scope_path AS text) AS scope_path,
                   total_vehicles, operational_count, maintenance_count, retired_count,
                   assigned_count, unassigned_count, unassigned_over_7d,
                   added_1d, removed_1d, added_7d, removed_7d,
                   total_drivers, drivers_active, drivers_unassigned
            FROM rpt.fleet_daily_rollup
            WHERE snapshot_date = CAST(:snapshotDate AS date)
            """;
    private static final String SQL_WITH_DESCENDANTS = SELECT
            + " AND scope_path <@ CAST(:scopePath AS ltree) ORDER BY scope_path";
    private static final String SQL_EXACT = SELECT
            + " AND scope_path = CAST(:scopePath AS ltree) ORDER BY scope_path";

    private final NamedParameterJdbcTemplate jdbc;

    public PostgresFleetDailyRollupQueryAdapter(JdbcTemplate jdbcTemplate) {
        this(jdbcTemplate, DEFAULT_TIMEOUT_SECONDS);
    }

    public PostgresFleetDailyRollupQueryAdapter(JdbcTemplate jdbcTemplate, int timeoutSeconds) {
        JdbcTemplate withTimeout = new JdbcTemplate(Objects.requireNonNull(jdbcTemplate.getDataSource()));
        withTimeout.setQueryTimeout(timeoutSeconds);
        this.jdbc = new NamedParameterJdbcTemplate(withTimeout);
    }

    @Override
    public List<FleetDailyRollup> findByDate(LocalDate snapshotDate, ScopeFilter filter) {
        MapSqlParameterSource params = new MapSqlParameterSource()
                .addValue("snapshotDate", snapshotDate)
                .addValue("scopePath", filter.path().toString());
        RowMapper<FleetDailyRollup> mapper = (rs, rowNum) -> new FleetDailyRollup(
                snapshotDate,
                ScopePath.parse(rs.getString("scope_path")),
                rs.getInt("total_vehicles"),
                rs.getInt("operational_count"),
                rs.getInt("maintenance_count"),
                rs.getInt("retired_count"),
                rs.getInt("assigned_count"),
                rs.getInt("unassigned_count"),
                rs.getInt("unassigned_over_7d"),
                rs.getObject("added_1d", Integer.class),
                rs.getObject("removed_1d", Integer.class),
                rs.getObject("added_7d", Integer.class),
                rs.getObject("removed_7d", Integer.class),
                rs.getInt("total_drivers"),
                rs.getInt("drivers_active"),
                rs.getInt("drivers_unassigned"));
        String sql = filter.includeDescendants() ? SQL_WITH_DESCENDANTS : SQL_EXACT;
        return ReportQueryTimeout.run(() -> jdbc.query(sql, params, mapper));
    }
}
