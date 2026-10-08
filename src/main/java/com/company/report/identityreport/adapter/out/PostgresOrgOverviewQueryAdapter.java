package com.company.report.identityreport.adapter.out;

import com.company.report.access.domain.ScopeFilter;
import com.company.report.identityreport.application.port.OrgOverviewQueryPort;
import com.company.report.identityreport.domain.OrgOverview;
import com.company.report.shared.adapter.out.ReportQueryTimeout;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;

import java.time.LocalDate;
import java.util.List;
import java.util.Objects;

/**
 * {@link OrgOverviewQueryPort} on rpt.org_daily_snapshot. Two fixed statements chosen by the access filter.
 * A branch-level caller gets no organization row: the row's counts include the other branches.
 */
public class PostgresOrgOverviewQueryAdapter implements OrgOverviewQueryPort {

    private static final String SELECT = """
            SELECT snapshot_date, organization_id, display_name, CAST(root_tenant_path AS text) AS root,
                   tenant_count, branch_count, vehicle_count, driver_count, user_count, active_user_count,
                   never_logged_in_count, logged_in_7d_count
            FROM rpt.org_daily_snapshot
            WHERE snapshot_date = CAST(:day AS date)
            """;
    // Country-level filter (e.g. "vn" with descendants) also shows that country's organizations with no root yet.
    private static final String SQL_WITH_DESCENDANTS = SELECT + """
              AND (root_tenant_path <@ CAST(:scope AS ltree)
                   OR (root_tenant_path IS NULL AND nlevel(CAST(:scope AS ltree)) = 1 AND country_code = :scope))
            ORDER BY display_name, organization_id
            """;
    private static final String SQL_EXACT = SELECT + """
              AND root_tenant_path = CAST(:scope AS ltree)
            ORDER BY display_name, organization_id
            """;

    private static final RowMapper<OrgOverview> MAPPER = (rs, i) -> new OrgOverview(
            rs.getObject("snapshot_date", LocalDate.class), rs.getLong("organization_id"), rs.getString("display_name"),
            rs.getString("root"), rs.getInt("tenant_count"), rs.getInt("branch_count"), rs.getInt("vehicle_count"),
            rs.getInt("driver_count"), rs.getInt("user_count"), rs.getInt("active_user_count"),
            rs.getInt("never_logged_in_count"), rs.getObject("logged_in_7d_count", Integer.class));

    private final NamedParameterJdbcTemplate jdbc;

    public PostgresOrgOverviewQueryAdapter(JdbcTemplate jdbcTemplate, int timeoutSeconds) {
        JdbcTemplate withTimeout = new JdbcTemplate(Objects.requireNonNull(jdbcTemplate.getDataSource()));
        withTimeout.setQueryTimeout(timeoutSeconds);
        this.jdbc = new NamedParameterJdbcTemplate(withTimeout);
    }

    @Override
    public List<OrgOverview> findByDate(LocalDate day, ScopeFilter filter) {
        MapSqlParameterSource params = new MapSqlParameterSource()
                .addValue("day", day)
                .addValue("scope", filter.path().toString());
        String sql = filter.includeDescendants() ? SQL_WITH_DESCENDANTS : SQL_EXACT;
        return ReportQueryTimeout.run(() -> jdbc.query(sql, params, MAPPER));
    }
}
