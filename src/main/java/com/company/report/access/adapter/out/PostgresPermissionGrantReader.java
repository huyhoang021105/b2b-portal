package com.company.report.access.adapter.out;

import com.company.report.access.application.port.PermissionGrantReader;
import com.company.report.access.domain.PermissionGrant;
import com.company.report.shared.ScopePath;
import org.springframework.jdbc.core.JdbcTemplate;

import java.util.List;
import java.util.Objects;

/**
 * {@link PermissionGrantReader} on authz.user_permission_grant. JdbcTemplate joins the transaction bound to the
 * thread, so a check made inside the writer's transaction reads on the writer's connection.
 */
public class PostgresPermissionGrantReader implements PermissionGrantReader {

    private final JdbcTemplate jdbc;

    public PostgresPermissionGrantReader(JdbcTemplate jdbc) {
        this.jdbc = Objects.requireNonNull(jdbc, "jdbc must not be null");
    }

    @Override
    public List<PermissionGrant> activeGrants(long userAccountId, String permissionCode, String countryCode) {
        return jdbc.query("""
                SELECT CAST(scope_tenant_path AS text), effect
                FROM authz.user_permission_grant
                WHERE user_account_id = ? AND permission_code = ? AND country_code = ? AND active AND revoked_at IS NULL
                """, (rs, i) -> new PermissionGrant(ScopePath.parse(rs.getString(1)), "ALLOW".equals(rs.getString(2))),
                userAccountId, permissionCode, countryCode);
    }
}
