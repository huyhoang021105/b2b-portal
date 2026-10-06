package com.company.report.integration;

import com.company.report.identityreport.adapter.out.PostgresDimTenantRefreshAdapter;
import com.company.report.identityreport.application.usecase.DimTenantRefreshService;
import com.company.report.shared.adapter.out.PostgresJobRunRecorder;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Phase 1 foundation on a real Postgres with every Flyway migration: dim_date range (V14),
 * the dim_tenant refresh job and the job_run_log lifecycle (decision 008).
 * <p>
 * Tests share one container and do not rely on run order: each one brings the dim in line with
 * the source first when it needs a known starting point.
 */
@Testcontainers
class JobFoundationIntegrationTest {

    private static final LocalDate DAY = LocalDate.of(2026, 9, 22);

    @Container
    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:15-alpine")
            .withDatabaseName("b2b_portal").withUsername("b2b_portal").withPassword("postgres")
            .withNetworkMode(System.getenv().getOrDefault("W4_TEST_NETWORK", "bridge"));

    private static JdbcTemplate jdbc;
    private static PostgresJobRunRecorder recorder;
    private static DimTenantRefreshService refreshService;

    @BeforeAll
    static void migrate() {
        Flyway.configure()
                .dataSource(POSTGRES.getJdbcUrl(), POSTGRES.getUsername(), POSTGRES.getPassword())
                .load().migrate();
        jdbc = new JdbcTemplate(new DriverManagerDataSource(
                POSTGRES.getJdbcUrl(), POSTGRES.getUsername(), POSTGRES.getPassword()));
        recorder = new PostgresJobRunRecorder(jdbc);
        refreshService = new DimTenantRefreshService(new PostgresDimTenantRefreshAdapter(jdbc), recorder);
    }

    // ---------------------------------------------------------------- dim_date

    @Test
    @DisplayName("dim_date covers every day from 2020-01-01 to 2035-12-31 without gaps")
    void dimDateCoversRange() {
        Map<String, Object> range = jdbc.queryForMap("""
                SELECT count(*) AS days, min(date_actual)::text AS first_day, max(date_actual)::text AS last_day
                FROM rpt.dim_date
                """);

        assertEquals(5844L, range.get("days"), "16 years incl. 4 leap years, no gaps");
        assertEquals("2020-01-01", range.get("first_day"));
        assertEquals("2035-12-31", range.get("last_day"));
    }

    @Test
    @DisplayName("dim_date iso_week, day_of_week and is_weekend follow ISO 8601 on edge days")
    void dimDateSampleDays() {
        // date, year, iso_week, day_of_week (1 = Monday), is_weekend — checked against java.time.IsoFields
        List<Object[]> samples = List.of(
                new Object[]{"2020-01-01", 2020, 1, 3, false},
                new Object[]{"2021-01-01", 2021, 53, 5, false},  // still ISO week 53 of 2020
                new Object[]{"2024-12-30", 2024, 1, 1, false},   // already ISO week 1 of 2025
                new Object[]{"2026-09-30", 2026, 40, 3, false},
                new Object[]{"2026-10-03", 2026, 40, 6, true},
                new Object[]{"2035-12-31", 2035, 1, 1, false});

        for (Object[] s : samples) {
            // Cast to int: pgjdbc returns smallint as Integer, keep the comparison type explicit.
            Map<String, Object> row = jdbc.queryForMap("""
                    SELECT year, iso_week::int AS iso_week, day_of_week::int AS day_of_week, is_weekend
                    FROM rpt.dim_date WHERE date_actual = CAST(? AS date)
                    """, s[0]);
            assertEquals(s[1], row.get("year"), s[0] + " year");
            assertEquals(s[2], row.get("iso_week"), s[0] + " iso_week");
            assertEquals(s[3], row.get("day_of_week"), s[0] + " day_of_week");
            assertEquals(s[4], row.get("is_weekend"), s[0] + " is_weekend");
        }
    }

    // ---------------------------------------------------------------- dim_tenant refresh

    @Test
    @DisplayName("refresh twice: second run changes nothing, not even updated_at")
    void refreshIsIdempotent() {
        refreshService.refresh(DAY);
        List<Map<String, Object>> before = dimTenantRows();

        int changed = refreshService.refresh(DAY);

        assertEquals(0, changed);
        assertEquals(before, dimTenantRows());
    }

    @Test
    @DisplayName("renaming a tenant at the source updates the dim row on the next refresh")
    void renameAtSourceIsCopied() {
        refreshService.refresh(DAY);
        jdbc.update("UPDATE identity.tenant SET display_name = 'Cau Giay (moi)' WHERE id = 3");

        int changed = refreshService.refresh(DAY);

        assertEquals(1, changed);
        assertEquals("Cau Giay (moi)",
                jdbc.queryForObject("SELECT display_name FROM rpt.dim_tenant WHERE tenant_id = 3", String.class));
    }

    @Test
    @DisplayName("a tenant added at the source is inserted into the dim")
    void newTenantIsInserted() {
        refreshService.refresh(DAY);
        jdbc.update("""
                INSERT INTO identity.tenant (id, country_code, tenant_path, parent_tenant_id, biz_type_id,
                                             org_unit_type, display_name, organization_id)
                VALUES (8, 'vn', 'vn.xanh_ha_noi.ba_dinh', 2, 'FLEET', 'BRANCH', 'Ba Dinh', 11)
                """);

        int changed = refreshService.refresh(DAY);

        assertEquals(1, changed);
        assertEquals("vn.xanh_ha_noi.ba_dinh", jdbc.queryForObject(
                "SELECT tenant_path::text FROM rpt.dim_tenant WHERE tenant_id = 8", String.class));
    }

    // ---------------------------------------------------------------- job_run_log lifecycle

    @Test
    @DisplayName("job_run_log: RUNNING on start, SUCCESS with row count and duration on succeed")
    void runningThenSuccess() {
        UUID runId = recorder.start("test_job_success", DAY);
        Map<String, Object> running = jobRun(runId);
        assertEquals("RUNNING", running.get("status"));
        assertNull(running.get("finished_at"));

        recorder.succeed(runId, 5);

        Map<String, Object> done = jobRun(runId);
        assertEquals("SUCCESS", done.get("status"));
        assertEquals(5, done.get("records_processed"));
        assertNotNull(done.get("finished_at"));
        assertTrue((Long) done.get("duration_ms") >= 0);
        assertNull(done.get("error_message"));
    }

    @Test
    @DisplayName("job_run_log: a failing job ends FAILED with a short message and the error is rethrown")
    void failingJobIsRecordedAsFailed() {
        DimTenantRefreshService failing = new DimTenantRefreshService(() -> {
            throw new IllegalStateException("source unreachable\nDetail: payload {\"vin\":\"RLLV1\"}");
        }, recorder);

        assertThrows(IllegalStateException.class, () -> failing.refresh(DAY));

        // The only FAILED dim_tenant_refresh run in this container is the one above.
        Map<String, Object> run = jdbc.queryForMap("""
                SELECT error_message, finished_at FROM ops.job_run_log
                WHERE job_name = 'dim_tenant_refresh' AND status = 'FAILED'
                """);
        assertEquals("IllegalStateException: source unreachable", run.get("error_message"));
        assertNotNull(run.get("finished_at"));
    }

    @Test
    @DisplayName("job_run_log: a finished run cannot be finished a second time")
    void finishedRunCannotChangeAgain() {
        UUID runId = recorder.start("test_job_twice", DAY);
        recorder.succeed(runId, 1);

        assertThrows(IllegalStateException.class, () -> recorder.fail(runId, "late failure"));
        assertEquals("SUCCESS", jobRun(runId).get("status"));
    }

    private static Map<String, Object> jobRun(UUID runId) {
        return jdbc.queryForMap("""
                SELECT status, records_processed, finished_at, duration_ms, error_message
                FROM ops.job_run_log WHERE run_id = ?
                """, runId);
    }

    private static List<Map<String, Object>> dimTenantRows() {
        return jdbc.queryForList("""
                SELECT tenant_id, tenant_path::text AS tenant_path, display_name, organization_id,
                       org_unit_type, parent_tenant_id, updated_at
                FROM rpt.dim_tenant ORDER BY tenant_id
                """);
    }
}
