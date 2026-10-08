package com.company.report.identityreport.adapter.out;

import com.company.report.access.domain.ScopeFilter;
import com.company.report.identityreport.application.port.UserListQueryPort;
import com.company.report.identityreport.domain.UserListItem;
import com.company.report.shared.adapter.out.ReportQueryTimeout;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;

import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;

/**
 * {@link UserListQueryPort} on rpt.user_daily_snapshot, keyset by user_account_id. Assembled only from the
 * constants below; request values are bound. display_name is never selected (personal data).
 */
public class PostgresUserListQueryAdapter implements UserListQueryPort {

    private static final String SELECT = """
            SELECT user_account_id, organization_id, CAST(tenant_path AS text) AS tenant, email_domain, account_active,
                   role_codes, first_login_at, last_login_at, days_since_login, membership_status
            FROM rpt.user_daily_snapshot
            WHERE snapshot_date = CAST(:day AS date) AND tenant_path IS NOT NULL
            """;
    private static final String SCOPE_WITH_DESCENDANTS = " AND tenant_path <@ CAST(:scope AS ltree)";
    private static final String SCOPE_EXACT = " AND tenant_path = CAST(:scope AS ltree)";
    private static final String NEVER_LOGGED_IN = " AND first_login_at IS NULL";
    private static final String HAS_LOGGED_IN = " AND first_login_at IS NOT NULL";
    private static final String ROLE = " AND :role = ANY(role_codes)";
    private static final String AFTER = " AND user_account_id > :afterId";

    private static final RowMapper<UserListItem> MAPPER = (rs, i) -> new UserListItem(
            rs.getLong("user_account_id"), rs.getObject("organization_id", Long.class), rs.getString("tenant"),
            rs.getString("email_domain"), rs.getBoolean("account_active"),
            Arrays.asList((String[]) rs.getArray("role_codes").getArray()), instant(rs.getTimestamp("first_login_at")),
            instant(rs.getTimestamp("last_login_at")), rs.getObject("days_since_login", Integer.class),
            rs.getString("membership_status"));

    private final NamedParameterJdbcTemplate jdbc;

    public PostgresUserListQueryAdapter(JdbcTemplate jdbcTemplate, int timeoutSeconds) {
        JdbcTemplate withTimeout = new JdbcTemplate(Objects.requireNonNull(jdbcTemplate.getDataSource()));
        withTimeout.setQueryTimeout(timeoutSeconds);
        this.jdbc = new NamedParameterJdbcTemplate(withTimeout);
    }

    @Override
    public List<UserListItem> page(LocalDate day, ScopeFilter filter, Boolean neverLoggedIn, String role,
                                   Long afterUserId, int limit) {
        StringBuilder sql = new StringBuilder(SELECT)
                .append(filter.includeDescendants() ? SCOPE_WITH_DESCENDANTS : SCOPE_EXACT);
        MapSqlParameterSource params = new MapSqlParameterSource()
                .addValue("day", day)
                .addValue("scope", filter.path().toString())
                .addValue("limit", limit);
        if (neverLoggedIn != null) {
            sql.append(neverLoggedIn ? NEVER_LOGGED_IN : HAS_LOGGED_IN);
        }
        if (role != null) {
            sql.append(ROLE);
            params.addValue("role", role);
        }
        if (afterUserId != null) {
            sql.append(AFTER);
            params.addValue("afterId", afterUserId);
        }
        sql.append(" ORDER BY user_account_id LIMIT :limit");
        return ReportQueryTimeout.run(() -> jdbc.query(sql.toString(), params, MAPPER));
    }

    private static Instant instant(Timestamp t) {
        return t == null ? null : t.toInstant();
    }
}
