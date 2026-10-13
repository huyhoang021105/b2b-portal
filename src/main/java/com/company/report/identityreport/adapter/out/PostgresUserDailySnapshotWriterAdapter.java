package com.company.report.identityreport.adapter.out;

import com.company.report.identityreport.application.port.UserDailySnapshotWriterPort;
import com.company.report.shared.adapter.out.PostgresDatasetRevisionWriter;
import com.company.report.shared.application.JobNames;
import com.company.report.shared.application.port.DatasetRevisionWriter;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Objects;
import java.util.UUID;

/**
 * Writes rpt.user_daily_snapshot for one day with a single INSERT ... SELECT, rules of decision 008
 * ("User"). "At D" means at the end of day D: dayEnd = (D+1) 00:00 Asia/Ho_Chi_Minh.
 * Only the domain of the email is stored, never the address (PII). The day is replaced as a whole
 * (DELETE + INSERT) in one transaction, like the other daily jobs.
 */
public class PostgresUserDailySnapshotWriterAdapter implements UserDailySnapshotWriterPort {

    private static final ZoneId REPORT_ZONE = ZoneId.of("Asia/Ho_Chi_Minh");

    private static final String DELETE_SQL = "DELETE FROM rpt.user_daily_snapshot WHERE snapshot_date = :snapshotDate";

    private static final String INSERT_SQL = """
            INSERT INTO rpt.user_daily_snapshot (
                snapshot_date, user_account_id, organization_id, tenant_path, email_domain, display_name,
                account_active, role_codes, first_login_at, last_login_at, days_since_login, scope_mode,
                membership_status, job_run_id)
            WITH
            -- Primary membership in effect at D (status not considered); several: latest active_from
            -- (NULL = earliest), then highest id. Same rule as org_daily_snapshot.
            primary_membership AS (
                SELECT DISTINCT ON (m.user_account_id)
                       m.user_account_id, m.primary_tenant_id, m.status
                FROM identity.user_membership m
                WHERE m.is_primary
                  AND (m.active_from IS NULL OR m.active_from < CAST(:dayEnd AS timestamptz))
                  AND (m.active_until IS NULL OR m.active_until >= CAST(:dayEnd AS timestamptz))
                ORDER BY m.user_account_id, m.active_from DESC NULLS LAST, m.id DESC
            ),
            -- Role in effect at D: started, not expired, not revoked yet. The active flag is not read:
            -- revoked_at carries when the role stopped.
            roles AS (
                SELECT r.user_account_id,
                       -- Sorted with COLLATE "C" so a re-run gives the same array whatever the DB locale.
                       array_agg(DISTINCT r.role_code COLLATE "C" ORDER BY r.role_code COLLATE "C") AS role_codes,
                       -- Widest scope among the roles: GLOBAL > SELF_AND_CHILDREN > SELF_ONLY.
                       CASE max(CASE r.scope_mode WHEN 'GLOBAL' THEN 3 WHEN 'SELF_AND_CHILDREN' THEN 2
                                                  WHEN 'SELF_ONLY' THEN 1 END)
                           WHEN 3 THEN 'GLOBAL' WHEN 2 THEN 'SELF_AND_CHILDREN' WHEN 1 THEN 'SELF_ONLY'
                       END AS scope_mode
                FROM authz.user_role_assignment r
                WHERE r.effective_from < CAST(:dayEnd AS timestamptz)
                  AND (r.effective_until IS NULL OR r.effective_until >= CAST(:dayEnd AS timestamptz))
                  AND (r.revoked_at IS NULL OR r.revoked_at >= CAST(:dayEnd AS timestamptz))
                GROUP BY r.user_account_id
            ),
            -- Successful logins only (decision 008 D4): LOGIN_FAILED is not a login.
            logins AS (
                SELECT actor_user_id, max(created_at) AS last_login_at
                FROM ops.audit_log
                WHERE action = 'LOGIN' AND created_at < CAST(:dayEnd AS timestamptz)
                GROUP BY actor_user_id
            )
            SELECT CAST(:snapshotDate AS date), u.id, t.organization_id, t.tenant_path,
                   -- Part after '@', lower case; NULL when there is no email or no '@' in it.
                   CASE WHEN strpos(u.email, '@') > 0 THEN lower(split_part(u.email, '@', 2)) END,
                   u.display_name, u.active,
                   COALESCE(ro.role_codes, CAST('{}' AS text[])),
                   -- A first login after D had not happened yet on D.
                   CASE WHEN u.first_login_at < CAST(:dayEnd AS timestamptz) THEN u.first_login_at END,
                   l.last_login_at,
                   CAST(:snapshotDate AS date) - CAST(l.last_login_at AT TIME ZONE 'Asia/Ho_Chi_Minh' AS date),
                   ro.scope_mode,
                   pm.status,
                   CAST(:jobRunId AS uuid)
            FROM identity.user_account u
            LEFT JOIN primary_membership pm ON pm.user_account_id = u.id
            LEFT JOIN rpt.dim_tenant t      ON t.tenant_id = pm.primary_tenant_id
            LEFT JOIN roles ro              ON ro.user_account_id = u.id
            LEFT JOIN logins l              ON l.actor_user_id = u.id
            WHERE u.created_at < CAST(:dayEnd AS timestamptz)
            """;

    private final NamedParameterJdbcTemplate jdbc;
    private final TransactionTemplate transaction;
    private final DatasetRevisionWriter revisions;

    public PostgresUserDailySnapshotWriterAdapter(JdbcTemplate jdbcTemplate) {
        this.jdbc = new NamedParameterJdbcTemplate(jdbcTemplate);
        this.transaction = new TransactionTemplate(new DataSourceTransactionManager(
                Objects.requireNonNull(jdbcTemplate.getDataSource(), "JdbcTemplate has no DataSource")));
        this.revisions = new PostgresDatasetRevisionWriter(jdbcTemplate);
    }

    @Override
    public int replaceDay(LocalDate day, UUID jobRunId) {
        Objects.requireNonNull(day, "day");
        MapSqlParameterSource params = new MapSqlParameterSource()
                .addValue("snapshotDate", day)
                .addValue("dayEnd", day.plusDays(1).atStartOfDay(REPORT_ZONE).toOffsetDateTime())
                .addValue("jobRunId", Objects.requireNonNull(jobRunId, "jobRunId").toString());
        Integer rows = transaction.execute(status -> {
            jdbc.update(DELETE_SQL, params);
            int written = jdbc.update(INSERT_SQL, params);
            revisions.bump(JobNames.USER_DAILY_SNAPSHOT, day);   // commits with the rows, or not at all
            return written;
        });
        return rows == null ? 0 : rows;
    }
}
