package com.company.report.identityreport.adapter.out;

import com.company.report.identityreport.application.port.OrgDailySnapshotWriterPort;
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
 * Writes rpt.org_daily_snapshot for one day with a single INSERT ... SELECT, rules of decision 008
 * ("Organization"). "At D" means at the end of day D: dayEnd = (D+1) 00:00 Asia/Ho_Chi_Minh.
 * The source keeps no history for names, flags and statuses, so those are the current values.
 * The day is replaced as a whole (DELETE + INSERT) in one transaction, like the fleet jobs.
 */
public class PostgresOrgDailySnapshotWriterAdapter implements OrgDailySnapshotWriterPort {

    private static final ZoneId REPORT_ZONE = ZoneId.of("Asia/Ho_Chi_Minh");

    private static final String DELETE_SQL = "DELETE FROM rpt.org_daily_snapshot WHERE snapshot_date = :snapshotDate";

    private static final String INSERT_SQL = """
            INSERT INTO rpt.org_daily_snapshot (
                snapshot_date, organization_id, country_code, display_name, tax_code, industry, is_b2b, org_active,
                root_tenant_path, tenant_count, branch_count, vehicle_count, driver_count, user_count,
                active_user_count, never_logged_in_count, logged_in_7d_count, is_new, job_run_id)
            WITH
            orgs AS (
                SELECT o.*
                FROM identity.organization o
                WHERE o.created_at < CAST(:dayEnd AS timestamptz)
            ),
            tenants AS (
                SELECT organization_id,
                       count(*)                                          AS tenant_count,
                       count(*) FILTER (WHERE org_unit_type = 'BRANCH')  AS branch_count
                FROM rpt.dim_tenant
                WHERE organization_id IS NOT NULL
                GROUP BY organization_id
            ),
            -- Root = the org's node whose parent is not in the org. None, or more than one: NULL.
            roots AS (
                SELECT t.organization_id,
                       CASE WHEN count(*) = 1 THEN (array_agg(t.tenant_path))[1] END AS root_tenant_path
                FROM rpt.dim_tenant t
                LEFT JOIN rpt.dim_tenant parent ON parent.tenant_id = t.parent_tenant_id
                WHERE t.organization_id IS NOT NULL
                  AND parent.organization_id IS DISTINCT FROM t.organization_id
                GROUP BY t.organization_id
            ),
            -- Same vehicles as fleet_daily_rollup.total_vehicles at the root (invariant, decision 006).
            vehicles AS (
                SELECT r.organization_id, count(*) AS vehicle_count
                FROM roots r
                JOIN rpt.vehicle_daily_snapshot v
                  ON v.snapshot_date = CAST(:snapshotDate AS date)
                 AND v.owning_tenant_path <@ r.root_tenant_path
                GROUP BY r.organization_id
            ),
            drivers AS (
                SELECT organization_id, count(*) AS driver_count
                FROM biz.driver
                WHERE effective_from < CAST(:dayEnd AS timestamptz)
                  AND (effective_until IS NULL OR effective_until >= CAST(:dayEnd AS timestamptz))
                GROUP BY organization_id
            ),
            -- Each user existing at D with the primary membership in effect at D (status not considered);
            -- several: latest active_from (NULL = earliest), then highest id.
            user_at_day AS (
                SELECT DISTINCT ON (u.id)
                       u.id, u.active, m.primary_tenant_id,
                       (u.first_login_at IS NULL OR u.first_login_at >= CAST(:dayEnd AS timestamptz)) AS never_logged_in,
                       EXISTS (SELECT 1 FROM ops.audit_log a
                               WHERE a.actor_user_id = u.id AND a.action = 'LOGIN'
                                 AND a.created_at >= CAST(:weekStart AS timestamptz)
                                 AND a.created_at < CAST(:dayEnd AS timestamptz))                  AS logged_in_7d
                FROM identity.user_account u
                JOIN identity.user_membership m
                  ON m.user_account_id = u.id
                 AND m.is_primary
                 AND (m.active_from IS NULL OR m.active_from < CAST(:dayEnd AS timestamptz))
                 AND (m.active_until IS NULL OR m.active_until >= CAST(:dayEnd AS timestamptz))
                WHERE u.created_at < CAST(:dayEnd AS timestamptz)
                ORDER BY u.id, m.active_from DESC NULLS LAST, m.id DESC
            ),
            users AS (
                SELECT t.organization_id,
                       count(*)                                  AS user_count,
                       count(*) FILTER (WHERE ud.active)          AS active_user_count,
                       count(*) FILTER (WHERE ud.never_logged_in) AS never_logged_in_count,
                       count(*) FILTER (WHERE ud.logged_in_7d)    AS logged_in_7d_count
                FROM user_at_day ud
                JOIN rpt.dim_tenant t ON t.tenant_id = ud.primary_tenant_id
                WHERE t.organization_id IS NOT NULL
                GROUP BY t.organization_id
            )
            SELECT CAST(:snapshotDate AS date), o.id, o.country_code, o.display_name, o.tax_code, o.industry,
                   o.is_b2b, o.active, r.root_tenant_path,
                   COALESCE(t.tenant_count, 0), COALESCE(t.branch_count, 0), COALESCE(v.vehicle_count, 0),
                   COALESCE(d.driver_count, 0), COALESCE(us.user_count, 0), COALESCE(us.active_user_count, 0),
                   COALESCE(us.never_logged_in_count, 0), COALESCE(us.logged_in_7d_count, 0),
                   -- New = present on D, absent on D-1. On the first day there is no D-1: false.
                   CAST(:compareWithPreviousDay AS boolean)
                       AND NOT EXISTS (SELECT 1 FROM rpt.org_daily_snapshot p
                                       WHERE p.snapshot_date = CAST(:snapshotDate AS date) - 1
                                         AND p.organization_id = o.id),
                   CAST(:jobRunId AS uuid)
            FROM orgs o
            LEFT JOIN tenants t ON t.organization_id = o.id
            LEFT JOIN roots r   ON r.organization_id = o.id
            LEFT JOIN vehicles v ON v.organization_id = o.id
            LEFT JOIN drivers d ON d.organization_id = o.id
            LEFT JOIN users us  ON us.organization_id = o.id
            """;

    private final NamedParameterJdbcTemplate jdbc;
    private final TransactionTemplate transaction;
    private final DatasetRevisionWriter revisions;

    public PostgresOrgDailySnapshotWriterAdapter(JdbcTemplate jdbcTemplate) {
        this.jdbc = new NamedParameterJdbcTemplate(jdbcTemplate);
        this.transaction = new TransactionTemplate(new DataSourceTransactionManager(
                Objects.requireNonNull(jdbcTemplate.getDataSource(), "JdbcTemplate has no DataSource")));
        this.revisions = new PostgresDatasetRevisionWriter(jdbcTemplate);
    }

    @Override
    public int replaceDay(LocalDate day, boolean compareWithPreviousDay, UUID jobRunId) {
        Objects.requireNonNull(day, "day");
        MapSqlParameterSource params = new MapSqlParameterSource()
                .addValue("snapshotDate", day)
                .addValue("dayEnd", day.plusDays(1).atStartOfDay(REPORT_ZONE).toOffsetDateTime())
                .addValue("weekStart", day.minusDays(6).atStartOfDay(REPORT_ZONE).toOffsetDateTime())
                .addValue("compareWithPreviousDay", compareWithPreviousDay)
                .addValue("jobRunId", Objects.requireNonNull(jobRunId, "jobRunId").toString());
        Integer rows = transaction.execute(status -> {
            jdbc.update(DELETE_SQL, params);
            int written = jdbc.update(INSERT_SQL, params);
            revisions.bump(JobNames.ORG_DAILY_SNAPSHOT, day);   // commits with the rows, or not at all
            return written;
        });
        return rows == null ? 0 : rows;
    }
}
