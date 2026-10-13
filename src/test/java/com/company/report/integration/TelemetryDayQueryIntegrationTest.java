package com.company.report.integration;

import com.company.report.access.adapter.out.PostgresScopeGrantReader;
import com.company.report.access.application.usecase.ReportAccessService;
import com.company.report.access.domain.ScopeAccessDeniedException;
import com.company.report.telemetry.adapter.out.PostgresTelemetryDayQueryAdapter;
import com.company.report.telemetry.application.usecase.TelemetryDayService;
import com.company.report.telemetry.domain.*;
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
class TelemetryDayQueryIntegrationTest {
    @Container static final PostgreSQLContainer<?> DB = new PostgreSQLContainer<>("postgres:15-alpine")
            .withUsername("b2b_portal").withPassword("test")
            .withNetworkMode(System.getenv().getOrDefault("W4_TEST_NETWORK", "bridge"));
    private static final String NODE = "vn.xanh_ha_noi";
    private static final LocalDate DAY = LocalDate.of(2026,9,22);
    private static JdbcTemplate jdbc;
    private static ReportAccessService access;
    private static TelemetryDayService reports;

    @BeforeAll static void setup() {
        jdbc = MockFleetEvents.migrate(DB);
        new ResourceDatabasePopulator(new ClassPathResource("telemetry/scoped-daily.sql")).execute(jdbc.getDataSource());
        access = new ReportAccessService(new PostgresScopeGrantReader(jdbc), Clock.fixed(Instant.parse("2026-10-13T08:00:00Z"), ZoneOffset.UTC));
        reports = new TelemetryDayService(new PostgresTelemetryDayQueryAdapter(jdbc,5));
    }
    private static TelemetryDayQuery query(long user, String node) {
        return new TelemetryDayQuery(DAY, access.filterFor(user, ScopePath.parse(node)));
    }
    private static List<Long> ids(List<TelemetryVehicleItem> rows) { return rows.stream().map(TelemetryVehicleItem::vehicleId).toList(); }

    @Test void scopedDailyUsesFleetDenominatorAndLatestAllowedMetrics() {
        var self = reports.daily(query(7002,NODE));
        assertEquals(6,self.vehiclesTotal()); assertEquals(4,self.vehiclesReporting()); assertEquals(2,self.vehiclesSilent());
        assertEquals(3,self.vehiclesMissing()); assertEquals(0.6667,self.reportingRate().value().doubleValue(),1e-9);
        assertEquals(80,self.avgSohPct()); assertEquals(1,self.vehiclesSohBelow80()); assertEquals(1,self.vehiclesTempAlert());
        var tree = reports.daily(query(7005,NODE));
        assertEquals(8,tree.vehiclesTotal()); assertEquals(5,tree.vehiclesReporting()); assertEquals(3,tree.vehiclesSilent());
        assertEquals(4,tree.vehiclesMissing()); assertEquals(0.625,tree.reportingRate().value().doubleValue(),1e-9);
        assertEquals(80,tree.avgSohPct()); assertEquals(tree,reports.daily(query(7036,NODE)));
        var child = reports.daily(query(7005,NODE + ".cau_giay"));
        assertEquals(2,child.vehiclesTotal()); assertEquals(1,child.vehiclesReporting()); assertEquals(0,child.vehiclesSohBelow80());
        assertEquals(0,child.vehiclesTempAlert()); assertEquals(1,reports.daily(query(7036,"us.company")).vehiclesTotal());
        assertThrows(ScopeAccessDeniedException.class, () -> query(7002,NODE + ".cau_giay"));
        assertThrows(ScopeAccessDeniedException.class, () -> query(7005,NODE + "_other"));
        assertThrows(ScopeAccessDeniedException.class, () -> query(7005,"us.company"));
    }

    @Test void missingFilterKeepsNullableMetricsSeparateFromDataStatus() {
        var own = query(7002,NODE);
        var missing = reports.vehicles(own,TelemetryStatus.MISSING,null,20);
        assertEquals(List.of(4000000002L,4000000004L,4000000006L),ids(missing.items())); assertNull(missing.nextVehicleId());
        var absent = missing.items().get(0); assertNull(absent.telemetryRevision()); assertNull(absent.sohPctLast());
        var hidden = missing.items().get(2); assertNull(hidden.telemetryRevision()); assertNull(hidden.jobRunId()); assertNull(hidden.cellTempMaxC());
        var rows = reports.vehicles(own,null,null,20).items();
        assertEquals(6,rows.size()); assertEquals(2,rows.get(0).telemetryRevision()); assertEquals(70,rows.get(0).sohPctLast());
        assertNotNull(rows.get(0).jobRunId()); assertEquals(DAY,rows.get(0).day()); assertEquals(NODE,rows.get(0).owningTenantPath().toString());
        assertNull(rows.get(0).odoEndKm()); assertNull(rows.get(0).licensePlate());
        assertEquals(TelemetryStatus.PARTIAL,rows.get(2).dataStatus()); assertNull(rows.get(2).sohPctLast());
        assertEquals(TelemetryStatus.NO_DATA,rows.get(4).dataStatus());
        assertEquals(List.of(4000000005L),ids(reports.vehicles(own,TelemetryStatus.NO_DATA,null,20).items()));
        assertEquals(1,missing.items().get(1).telemetryRevision()); // Explicit MISSING is a received snapshot.
        jdbc.update("INSERT INTO rpt.telemetry_daily_snapshot(snapshot_date,vehicle_id,revision,data_status,soh_pct_last) VALUES (?,4000000002,1,'COMPLETE',99)",DAY);
        try {
            var hiddenNull = reports.vehicles(query(7036,NODE),TelemetryStatus.MISSING,null,10).items().get(0);
            assertNull(hiddenNull.telemetryRevision()); assertNull(hiddenNull.sohPctLast());
            assertEquals(4,reports.daily(own).vehiclesReporting());
        } finally { jdbc.update("DELETE FROM rpt.telemetry_daily_snapshot WHERE snapshot_date=? AND vehicle_id=4000000002",DAY); }
    }

    @Test void keysetUsesBigintIdsAndFiltersBeforeLimit() {
        var query = query(7005,NODE);
        for (var filter : Arrays.asList(null,TelemetryStatus.MISSING)) {
            var found = new ArrayList<Long>(); Long after = null;
            do {
                var page = reports.vehicles(query,filter,after,1); assertEquals(1,page.items().size());
                found.addAll(ids(page.items())); after = page.nextVehicleId(); assertTrue(found.size() <= 8);
            } while (after != null);
            var expected = filter == null ? List.of(4000000001L,4000000002L,4000000003L,4000000004L,4000000005L,4000000006L,4000000007L,4000000008L)
                    : List.of(4000000002L,4000000004L,4000000006L,4000000008L);
            assertEquals(expected,found);
        }
        assertEquals(List.of(4000000010L),ids(reports.vehicles(query(7036,"us.company"),null,null,1).items()));
    }

    @Test void correctionReplacesLatestStatusWithoutChangingHistory() {
        var query = query(7002,NODE);
        jdbc.update("""
                INSERT INTO rpt.telemetry_daily_snapshot(snapshot_date,vehicle_id,revision,owning_tenant_path,data_status,soh_pct_last)
                VALUES (?::date,4000000002,1,?::ltree,'MISSING',NULL), (?::date,4000000002,2,?::ltree,'COMPLETE',95)
                """,DAY,NODE,DAY,NODE);
        try {
            assertEquals(List.of(4000000004L,4000000006L),ids(reports.vehicles(query,TelemetryStatus.MISSING,null,10).items()));
            var row = reports.vehicles(query,null,4000000001L,1).items().get(0); assertEquals(2,row.telemetryRevision());
            assertEquals(TelemetryStatus.COMPLETE,row.dataStatus()); assertEquals(5,reports.daily(query).vehiclesReporting());
            assertEquals(85,reports.daily(query).avgSohPct());
            assertEquals(2,jdbc.queryForObject("SELECT count(*) FROM rpt.telemetry_daily_snapshot WHERE snapshot_date=? AND vehicle_id=4000000002",Integer.class,DAY));
        } finally { jdbc.update("DELETE FROM rpt.telemetry_daily_snapshot WHERE snapshot_date=? AND vehicle_id=4000000002",DAY); }
    }

    @Test void emptyDayNullScopeAndPageCapValidation() {
        var query = query(7002,NODE); var empty = new TelemetryDayQuery(DAY.plusDays(2),query.scope());
        var daily = reports.daily(empty); assertEquals(0,daily.vehiclesTotal()); assertNull(daily.reportingRate()); assertNull(daily.avgSohPct());
        var page = reports.vehicles(empty,TelemetryStatus.MISSING,null,10); assertTrue(page.items().isEmpty()); assertNull(page.nextVehicleId());
        assertThrows(NullPointerException.class, () -> new TelemetryDayQuery(DAY,null));
        assertThrows(IllegalArgumentException.class, () -> TelemetryStatus.valueOf("INVALID"));
        assertThrows(IllegalArgumentException.class, () -> reports.vehicles(query,null,0L,10));
        assertThrows(IllegalArgumentException.class, () -> reports.vehicles(query,null,null,0));
        assertThrows(IllegalArgumentException.class, () -> reports.vehicles(query,null,null,201));
        assertThrows(IllegalArgumentException.class, () -> new PostgresTelemetryDayQueryAdapter(jdbc,5).vehicles(query,null,null,202));
        jdbc.update("""
                INSERT INTO rpt.vehicle_daily_snapshot(snapshot_date,vehicle_id,country_code,owning_tenant_path,owning_tenant_id,
                    vin,status,has_active_driver,unassigned_days,is_new,status_changed)
                SELECT ?::date,9000000000+g,'vn',?::ltree,2,'limit-fixture-' || g,'OPERATIONAL',false,0,false,false FROM generate_series(1,201) g
                """,DAY.plusDays(2),NODE);
        try {
            var silent = reports.daily(empty); assertEquals(201,silent.vehiclesMissing());
            assertEquals(0.0,silent.reportingRate().value().doubleValue(),1e-9); assertNull(silent.avgSohPct());
            var first = reports.vehicles(empty,TelemetryStatus.MISSING,null,200); assertEquals(200,first.items().size()); assertNotNull(first.nextVehicleId());
            var last = reports.vehicles(empty,TelemetryStatus.MISSING,first.nextVehicleId(),200);
            assertEquals(List.of(9000000201L),ids(last.items())); assertNull(last.nextVehicleId());
        } finally { jdbc.update("DELETE FROM rpt.vehicle_daily_snapshot WHERE vin LIKE 'limit-fixture-%'"); }
    }

    @Test void blockedQueryIsTranslatedToTimeout() throws Exception {
        try (var lock = jdbc.getDataSource().getConnection()) {
            lock.setAutoCommit(false);
            try (var statement = lock.createStatement()) {
                statement.execute("LOCK rpt.telemetry_daily_snapshot IN ACCESS EXCLUSIVE MODE");
                var limited = new TelemetryDayService(new PostgresTelemetryDayQueryAdapter(jdbc,1));
                assertThrows(QueryTimeoutException.class, () -> limited.daily(query(7002,NODE)));
            } finally { lock.rollback(); }
        }
    }
}
