package com.company.report.integration;

import com.company.report.access.adapter.out.PostgresScopeGrantReader;
import com.company.report.access.application.usecase.ReportAccessService;
import com.company.report.access.domain.ScopeAccessDeniedException;
import com.company.report.errorcase.adapter.out.PostgresActionListQueryAdapter;
import com.company.report.errorcase.application.usecase.ActionListService;
import com.company.report.errorcase.domain.*;
import com.company.report.shared.ScopePath;
import org.junit.jupiter.api.*;
import org.springframework.core.io.ClassPathResource;
import org.springframework.dao.QueryTimeoutException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.init.ResourceDatabasePopulator;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.*;
import java.time.*;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;

@Testcontainers
class ActionListQueryIntegrationTest {
    @Container static final PostgreSQLContainer<?> DB = new PostgreSQLContainer<>("postgres:15-alpine")
            .withUsername("b2b_portal").withPassword("test")
            .withNetworkMode(System.getenv().getOrDefault("W4_TEST_NETWORK", "bridge"));
    private static final String NODE = "vn.xanh_ha_noi";
    private static JdbcTemplate jdbc;
    private static ReportAccessService access;
    private static ActionListService reports;

    @BeforeAll static void setup() {
        jdbc = MockFleetEvents.migrate(DB);
        new ResourceDatabasePopulator(new ClassPathResource("actionlist/scoped-cases.sql")).execute(jdbc.getDataSource());
        access = new ReportAccessService(new PostgresScopeGrantReader(jdbc), Clock.fixed(Instant.parse("2026-10-12T08:00:00Z"), ZoneOffset.UTC));
        reports = new ActionListService(new PostgresActionListQueryAdapter(jdbc, 5));
    }

    private static ActionListQuery query(long user, String node, ActionListSort sort) {
        return new ActionListQuery(access.filterFor(user, ScopePath.parse(node)), null, null, null, null, sort);
    }
    private static List<String> ids(List<ErrorCase> rows) { return rows.stream().map(ErrorCase::getId).toList(); }

    @Test void scopedDefaultReturnsOnlyOpenCasesBeforeLimit() {
        var self = reports.page(query(7002, NODE, null), null, 200);
        assertEquals(List.of("case-a", "case-b", "case-c", "case-d", "case-k"), ids(self.items()));
        assertNull(self.next());
        var tree = reports.page(query(7005, NODE, null), null, 200);
        assertEquals(List.of("case-a", "case-b", "case-g", "case-c", "case-d", "case-k"), ids(tree.items()));
        assertEquals(ids(tree.items()), ids(reports.page(query(7036, NODE, null), null, 200).items()));
        assertEquals(List.of("case-a"), ids(reports.page(query(7002, NODE, null), null, 1).items()));
        assertEquals(List.of("case-g"), ids(reports.page(query(7005, NODE + ".cau_giay", null), null, 10).items()));
        assertEquals(List.of("case-i"), ids(reports.page(query(7036, "us.company", null), null, 10).items()));
        assertThrows(ScopeAccessDeniedException.class, () -> query(7002, NODE + ".cau_giay", null));
        assertThrows(ScopeAccessDeniedException.class, () -> query(7005, NODE + "_other", null));
        assertThrows(ScopeAccessDeniedException.class, () -> query(7005, "us.company", null));
    }

    @Test void explicitFiltersReadClosedCasesAndPreserveNullableFields() {
        var scope = query(7005, NODE, null).scope();
        var closed = new ActionListQuery(scope, Set.of(ErrorCaseStatus.RESOLVED, ErrorCaseStatus.WONT_FIX), null, null, null, null);
        var rows = reports.page(closed, null, 10).items();
        assertEquals(List.of("case-f", "case-e"), ids(rows));
        assertNull(rows.get(0).getDueAt()); assertNull(rows.get(0).getAssigneeUserId());
        assertEquals("operator", rows.get(1).getResolvedBy());
        assertEquals(Instant.parse("2026-10-12T15:00:00Z"), rows.get(1).getResolvedAt());
        assertEquals("done, \"checked\"\nreview", rows.get(1).getResolutionNote());
        var selected = new ActionListQuery(scope, Set.of(ErrorCaseStatus.NEW), ErrorSeverity.P1, "alice", "action-fixture", null);
        assertEquals(List.of("case-a", "case-g"), ids(reports.page(selected, null, 10).items()));
        var all = new ActionListQuery(scope, EnumSet.allOf(ErrorCaseStatus.class), null, null, null, null);
        assertEquals(8, reports.page(all, null, 20).items().size());
        assertEquals(Instant.parse("2026-10-12T12:00:00.123456Z"), reports.page(selected, null, 10).items().get(0).getLastSeenAt());
    }

    @Test void keysetPagesHaveNoGapsOrDuplicatesForAllWhitelistedOrders() {
        var expected = Map.of(ActionListSort.CASE_ID, List.of("case-a", "case-b", "case-c", "case-d", "case-g", "case-k"),
                ActionListSort.LAST_SEEN_DESC, List.of("case-a", "case-b", "case-g", "case-c", "case-d", "case-k"),
                ActionListSort.DUE_AT, List.of("case-c", "case-a", "case-d", "case-g", "case-b", "case-k"));
        for (var sort : ActionListSort.values()) for (int size : List.of(1, 2)) {
            var query = query(7005, NODE, sort); var found = new ArrayList<String>(); ActionListPosition after = null;
            do {
                var page = reports.page(query, after, size); assertFalse(page.items().isEmpty());
                found.addAll(ids(page.items())); after = page.next(); assertTrue(found.size() <= 6);
            } while (after != null);
            assertEquals(expected.get(sort), found);
        }
        var afterNull = new ActionListPosition(ActionListSort.DUE_AT, null, "case-b");
        assertEquals(List.of("case-k"), ids(reports.page(query(7005, NODE, ActionListSort.DUE_AT), afterNull, 10).items()));
    }

    @Test void boundFiltersEmptyResultsAndValidation() {
        var empty = reports.page(query(7036, "vn.empty", null), null, 10);
        assertTrue(empty.items().isEmpty()); assertNull(empty.next());
        var query = query(7005, NODE, null);
        assertTrue(reports.page(new ActionListQuery(query.scope(), null, null, null, "x' OR true --", null), null, 10).items().isEmpty());
        assertTrue(reports.page(new ActionListQuery(query.scope(), null, null, "alice' OR true --", null, null), null, 10).items().isEmpty());
        assertTrue(reports.page(query(7005, NODE, ActionListSort.CASE_ID), new ActionListPosition(ActionListSort.CASE_ID, null, "z' OR true --"), 10).items().isEmpty());
        assertThrows(IllegalArgumentException.class, () -> reports.page(query, new ActionListPosition(ActionListSort.DUE_AT, null, "case-b"), 10));
        assertThrows(IllegalArgumentException.class, () -> ActionListSort.valueOf("id; DROP TABLE ops.error_case"));
        assertThrows(IllegalArgumentException.class, () -> new ActionListQuery(query.scope(), Set.of(), null, null, null, null));
        assertThrows(IllegalArgumentException.class, () -> new ActionListQuery(query.scope(), null, null, " ", null, null));
        assertThrows(IllegalArgumentException.class, () -> new ActionListQuery(query.scope(), null, null, null, "x".repeat(51), null));
        assertThrows(IllegalArgumentException.class, () -> new ActionListPosition(ActionListSort.LAST_SEEN_DESC, null, "case-a"));
        assertThrows(IllegalArgumentException.class, () -> new ActionListPosition(ActionListSort.CASE_ID, Instant.now(), "case-a"));
        assertThrows(IllegalArgumentException.class, () -> reports.page(query, null, 0));
        assertThrows(IllegalArgumentException.class, () -> reports.page(query, null, 201));
        assertThrows(IllegalArgumentException.class, () -> new PostgresActionListQueryAdapter(jdbc, 5).page(query, null, 202));
    }

    @Test void maximumPageUsesOneExtraRowAndCanReadRemainder() {
        jdbc.update("""
                INSERT INTO ops.error_case(id,fingerprint,source,component,error_category,error_code,title,severity,tenant_path)
                SELECT 'limit-' || lpad(g::text,4,'0'), md5(g::text), 'TEST', 'limit-fixture', 'INFRA', 'CASE', 'limit', 'P2', ?::ltree
                FROM generate_series(1,201) g
                """, NODE);
        try {
            var query = new ActionListQuery(query(7002, NODE, null).scope(), null, null, null, "limit-fixture", ActionListSort.CASE_ID);
            var first = reports.page(query, null, 200); assertEquals(200, first.items().size()); assertNotNull(first.next());
            var last = reports.page(query, first.next(), 200); assertEquals(List.of("limit-0201"), ids(last.items())); assertNull(last.next());
        } finally { jdbc.update("DELETE FROM ops.error_case WHERE component = 'limit-fixture'"); }
    }

    @Test void blockedQueryIsTranslatedToTimeout() throws Exception {
        try (var lock = jdbc.getDataSource().getConnection()) {
            lock.setAutoCommit(false);
            try (var statement = lock.createStatement()) {
                statement.execute("LOCK ops.error_case IN ACCESS EXCLUSIVE MODE");
                var limited = new ActionListService(new PostgresActionListQueryAdapter(jdbc, 1));
                assertThrows(QueryTimeoutException.class, () -> limited.page(query(7002, NODE, null), null, 10));
            } finally { lock.rollback(); }
        }
    }
}
