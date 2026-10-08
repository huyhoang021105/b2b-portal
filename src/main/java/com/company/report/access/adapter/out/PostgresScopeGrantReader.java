package com.company.report.access.adapter.out;

import com.company.report.access.application.port.ScopeGrantReader;
import com.company.report.access.domain.ScopeGrant;
import com.company.report.access.domain.ScopeMode;
import com.company.report.shared.ScopePath;
import org.springframework.jdbc.core.JdbcTemplate;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Objects;

/** {@link ScopeGrantReader} on authz.user_role_assignment. Every role gives the same read scope (report access). */
public class PostgresScopeGrantReader implements ScopeGrantReader {

    private final JdbcTemplate jdbc;

    public PostgresScopeGrantReader(JdbcTemplate jdbc) {
        this.jdbc = Objects.requireNonNull(jdbc, "jdbc must not be null");
    }

    @Override
    public List<ScopeGrant> activeGrants(long userAccountId, Instant at) {
        Timestamp now = Timestamp.from(Objects.requireNonNull(at, "at must not be null"));
        return jdbc.query("""
                SELECT DISTINCT CAST(scope_node AS text), scope_mode
                FROM authz.user_role_assignment
                WHERE user_account_id = ? AND active AND revoked_at IS NULL
                  AND effective_from <= ? AND (effective_until IS NULL OR effective_until > ?)
                ORDER BY 1, 2
                """, (rs, i) -> new ScopeGrant(ScopePath.parse(rs.getString(1)), ScopeMode.valueOf(rs.getString(2))),
                userAccountId, now, now);
    }
}
