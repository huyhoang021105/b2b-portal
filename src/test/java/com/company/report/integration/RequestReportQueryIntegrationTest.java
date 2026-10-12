package com.company.report.integration;

import com.company.report.access.adapter.out.PostgresScopeGrantReader;
import com.company.report.access.application.usecase.ReportAccessService;
import com.company.report.access.domain.ScopeAccessDeniedException;
import com.company.report.requestreport.adapter.out.PostgresRequestReportQueryAdapter;
import com.company.report.requestreport.application.usecase.RequestReportService;
import com.company.report.requestreport.domain.RequestReportQuery;
import com.company.report.shared.ScopePath;
import org.junit.jupiter.api.*;
import org.springframework.core.io.ClassPathResource;
import org.springframework.dao.QueryTimeoutException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.init.ResourceDatabasePopulator;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.*;
import java.time.*;
import static org.junit.jupiter.api.Assertions.*;

@Testcontainers
class RequestReportQueryIntegrationTest {
    @Container static final PostgreSQLContainer<?> DB = new PostgreSQLContainer<>("postgres:15-alpine")
            .withUsername("b2b_portal").withPassword("test").withCommand("postgres", "-c", "timezone=Pacific/Chatham")
            .withNetworkMode(System.getenv().getOrDefault("W4_TEST_NETWORK", "bridge"));
    private static final String NODE = "vn.xanh_ha_noi";
    private static final Instant FROM = Instant.parse("2026-09-21T19:00:00Z"), TO = FROM.plusSeconds(7200);
    private static JdbcTemplate jdbc;
    private static ReportAccessService access;
    private static RequestReportService reports;

    @BeforeAll static void setup() {
        jdbc = MockFleetEvents.migrate(DB);
        new ResourceDatabasePopulator(new ClassPathResource("requestreport/scoped-requests.sql")).execute(jdbc.getDataSource());
        access = new ReportAccessService(new PostgresScopeGrantReader(jdbc), Clock.fixed(Instant.parse("2026-10-12T08:00:00Z"), ZoneOffset.UTC));
        reports = new RequestReportService(new PostgresRequestReportQueryAdapter(jdbc, 5));
    }

    private static RequestReportQuery query(long user, String node, String component, String route) {
        return new RequestReportQuery(FROM, TO, access.filterFor(user, ScopePath.parse(node)), component, route);
    }

    @Test void selfOnlyUsesOwnRawRequestsAndInterpolatedPercentiles() {
        var rows = reports.hourly(query(7002, NODE, "fleet", "/vehicles"));
        assertEquals(2, rows.size());
        var first = rows.get(0);
        assertEquals(FROM, first.bucketHour()); // 02:00 +07, independent of the server's fractional-hour timezone.
        assertEquals(3, first.totalRequests()); assertEquals(2, first.errorCount());
        assertEquals(66.67, first.errorRatePct().doubleValue(), 1e-9);
        assertEquals(0, first.clientError4xx()); assertEquals(1, first.serverError5xx()); assertEquals(1, first.timeoutCount());
        assertEquals(20, first.p50DurationMs(), 1e-9); assertEquals(92.9, first.p95DurationMs(), 1e-9);
        assertEquals(99.38, first.p99DurationMs(), 1e-9);
        assertEquals(1, rows.get(1).totalRequests()); assertEquals(50, rows.get(1).p95DurationMs(), 1e-9);
    }

    @Test void subtreeAndGlobalFiltersPrecedeAggregation() {
        var first = reports.hourly(query(7005, NODE, "fleet", "/vehicles")).get(0);
        assertEquals(6, first.totalRequests()); assertEquals(4, first.errorCount());
        assertEquals(35, first.p50DurationMs(), 1e-9); assertEquals(90.75, first.p95DurationMs(), 1e-9);
        assertEquals(98.95, first.p99DurationMs(), 1e-9); assertEquals(2, first.clientError4xx());
        assertEquals(3, reports.hourly(query(7005, NODE, null, null)).size());
        assertEquals(reports.hourly(query(7005, NODE, "fleet", "/vehicles")), reports.hourly(query(7036, NODE, "fleet", "/vehicles")));
        assertEquals(1, reports.hourly(query(7036, "us.company", null, null)).get(0).totalRequests());
        assertEquals(3, reports.hourly(query(7005, NODE + ".cau_giay", null, null)).get(0).totalRequests());
        assertThrows(ScopeAccessDeniedException.class, () -> query(7005, NODE + "_other", null, null));
        assertThrows(ScopeAccessDeniedException.class, () -> query(7002, NODE + ".cau_giay", null, null));
        assertThrows(ScopeAccessDeniedException.class, () -> query(7005, "us.company", null, null));
    }

    @Test void topErrorsUseAllRouteRequestsAsDenominatorAndStableOrder() {
        var filter = query(7005, NODE, "fleet", "/vehicles");
        var rows = reports.topErrors(filter, 100);
        assertEquals(3, rows.size()); assertEquals("BAD", rows.get(0).errorCode());
        assertEquals(2, rows.get(0).errorCount()); assertEquals(7, rows.get(0).totalRequests());
        assertEquals(28.57, rows.get(0).errorRatePct().doubleValue(), 1e-9);
        assertEquals("INFRA", rows.get(1).errorCategory()); assertEquals("NONE", rows.get(2).errorCategory());
        assertNull(rows.get(2).errorCode()); assertEquals(1, rows.get(2).timeoutCount());
        assertEquals(rows, reports.topErrors(filter, 100)); assertEquals(rows.subList(0, 1), reports.topErrors(filter, 1));
        var own = reports.topErrors(query(7002, NODE, "fleet", "/vehicles"), 100);
        assertEquals(2, own.size()); assertEquals(4, own.get(0).totalRequests());
        assertEquals(25, own.get(0).errorRatePct().doubleValue(), 1e-9);
    }

    @Test void emptyAndSuccessOnlyResultsAndBoundFilters() {
        var empty = query(7036, "vn.empty", null, null);
        assertTrue(reports.hourly(empty).isEmpty()); assertTrue(reports.topErrors(empty, 10).isEmpty());
        var success = query(7005, NODE, "gateway", "/health");
        assertTrue(reports.topErrors(success, 10).isEmpty());
        assertEquals(0, reports.hourly(success).get(0).errorCount());
        assertTrue(reports.hourly(query(7005, NODE, "fleet' OR true --", null)).isEmpty());
        assertTrue(reports.topErrors(query(7005, NODE, null, "/vehicles' OR true --"), 10).isEmpty());
        assertThrows(IllegalArgumentException.class, () -> reports.topErrors(success, 0));
        assertThrows(IllegalArgumentException.class, () -> reports.topErrors(success, 101));
        assertThrows(IllegalArgumentException.class, () -> new RequestReportQuery(FROM, FROM, success.scope(), null, null));
        assertThrows(IllegalArgumentException.class, () -> new RequestReportQuery(FROM, FROM.plus(Duration.ofDays(32)), success.scope(), null, null));
    }

    @Test void excessiveHourlyRowsAreRejectedRatherThanSilentlyTruncated() {
        jdbc.update("""
                INSERT INTO ops.request_log(occurred_at, country_code, tenant_path, request_id, http_method,
                    route_template, http_status, duration_ms, outcome, component)
                SELECT ?::timestamptz, 'vn', ?::ltree, gen_random_uuid(), 'GET', '/' || g, 200, 1, 'SUCCESS', 'limit-fixture'
                FROM generate_series(1, 1001) g
                """, FROM.toString(), NODE);
        try { assertThrows(IllegalArgumentException.class, () -> reports.hourly(query(7002, NODE, "limit-fixture", null))); }
        finally { jdbc.update("DELETE FROM ops.request_log WHERE component = 'limit-fixture'"); }
    }

    @Test void blockedQueryIsTranslatedToTimeout() throws Exception {
        try (var lock = jdbc.getDataSource().getConnection()) {
            lock.setAutoCommit(false);
            try (var statement = lock.createStatement()) {
                statement.execute("LOCK ops.request_log IN ACCESS EXCLUSIVE MODE");
                var limited = new RequestReportService(new PostgresRequestReportQueryAdapter(jdbc, 1));
                assertThrows(QueryTimeoutException.class, () -> limited.hourly(query(7002, NODE, null, null)));
            } finally { lock.rollback(); }
        }
    }
}
