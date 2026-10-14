package com.company.report.integration;

import com.company.report.telemetry.adapter.out.*;
import com.company.report.telemetry.domain.*;
import com.company.report.dataexport.adapter.out.TelemetryParquetExporter;
import com.company.report.shared.adapter.out.PostgresDatasetRevisionWriter;
import com.company.report.shared.ScopePath;
import com.company.report.access.adapter.out.PostgresScopeGrantReader;
import com.company.report.access.application.usecase.ReportAccessService;
import com.company.report.access.domain.*;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.init.ResourceDatabasePopulator;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.*;
import java.nio.file.*;
import java.sql.*;
import java.time.*;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;

@Testcontainers
class TelemetryProjectionExportIntegrationTest {
    @Container static final PostgreSQLContainer<?> DB=new PostgreSQLContainer<>("postgres:15-alpine")
        .withUsername("b2b_portal").withPassword("test")
        .withNetworkMode(System.getenv().getOrDefault("W4_TEST_NETWORK","bridge"));
    static final LocalDate DAY=LocalDate.parse("2026-09-22");
    static JdbcTemplate jdbc;static ReportAccessService access;
    static TelemetryViewRefresher view;
    @BeforeAll static void setup() {
        jdbc=MockFleetEvents.migrate(DB);
        new ResourceDatabasePopulator(new ClassPathResource("telemetry/scoped-daily.sql")).execute(jdbc.getDataSource());
        access=new ReportAccessService(new PostgresScopeGrantReader(jdbc),Clock.systemUTC());
        bump("fleet_vehicle_snapshot");bump("telemetry_daily_snapshot");
        view=new TelemetryViewRefresher(jdbc);
    }
    static void bump(String dataset) {
        new TransactionTemplate(new DataSourceTransactionManager(jdbc.getDataSource())).executeWithoutResult(s->new PostgresDatasetRevisionWriter(jdbc).bump(dataset,DAY));
    }
    @Test void rawAndViewMatchForEveryScopeModeIncludingHiddenLatestRevision() {
        var raw=new PostgresTelemetryDayQueryAdapter(jdbc,5);
        var materialized=new PostgresTelemetryDayQueryAdapter(jdbc,5,day->view.current(day)!=null);
        view.refresh(); assertNotNull(view.current(DAY));
        for(long caller:List.of(7002L,7005L,7036L)) {
            var query=new TelemetryDayQuery(DAY,access.filterFor(caller,ScopePath.parse("vn.xanh_ha_noi")));
            assertEquals(raw.daily(query),materialized.daily(query));
            for(var status:Arrays.asList(null,TelemetryStatus.MISSING,TelemetryStatus.COMPLETE,TelemetryStatus.PARTIAL,TelemetryStatus.NO_DATA))
                assertEquals(raw.vehicles(query,status,null,201),materialized.vehicles(query,status,null,201));
        }
        var self=new TelemetryDayQuery(DAY,access.filterFor(7002,ScopePath.parse("vn.xanh_ha_noi")));
        var hidden=materialized.vehicles(self,null,4000000005L,1).get(0);
        assertNull(hidden.telemetryRevision());assertNull(hidden.sohPctLast());assertNull(hidden.jobRunId());
    }
    @Test void sourceCommitInvalidatesViewRollbackDoesNotAndRefreshPublishesItsOwnVersion() {
        view.refresh();var before=view.current(DAY);
        var tx=new TransactionTemplate(new DataSourceTransactionManager(jdbc.getDataSource()));
        tx.executeWithoutResult(s->{new PostgresDatasetRevisionWriter(jdbc).bump("telemetry_daily_snapshot",DAY);s.setRollbackOnly();});
        assertEquals(before,view.current(DAY));
        tx.executeWithoutResult(s->{
            jdbc.update("UPDATE rpt.telemetry_daily_snapshot SET soh_pct_last=71 WHERE snapshot_date=? AND vehicle_id=4000000001 AND revision=2",DAY);
            new PostgresDatasetRevisionWriter(jdbc).bump("telemetry_daily_snapshot",DAY);
        });
        assertNull(view.current(DAY));
        var query=new TelemetryDayQuery(DAY,new ScopeFilter(ScopePath.parse("vn.xanh_ha_noi"),false));
        assertEquals(new PostgresTelemetryDayQueryAdapter(jdbc,5).daily(query),
            new PostgresTelemetryDayQueryAdapter(jdbc,5,day->view.current(day)!=null).daily(query));
        view.refresh();assertTrue(view.current(DAY).revision()>before.revision());
        assertNotNull(view.current(DAY).committedAt());
        jdbc.update("UPDATE rpt.telemetry_daily_snapshot SET soh_pct_last=70 WHERE snapshot_date=? AND vehicle_id=4000000001 AND revision=2",DAY);
        bump("telemetry_daily_snapshot");
    }
    @Test void repeatableReadPinsViewAndSourceDuringConcurrentCorrection() throws Exception {
        view.refresh();
        var query=new TelemetryDayQuery(DAY,new ScopeFilter(ScopePath.parse("vn.xanh_ha_noi"),false));
        var tx=new TransactionTemplate(new DataSourceTransactionManager(jdbc.getDataSource()));
        tx.setReadOnly(true);tx.setIsolationLevel(org.springframework.transaction.TransactionDefinition.ISOLATION_REPEATABLE_READ);
        var pool=java.util.concurrent.Executors.newSingleThreadExecutor();
        try {
            tx.executeWithoutResult(ignored->{
                var before=view.current(DAY);assertNotNull(before);
                var old=new PostgresTelemetryDayQueryAdapter(jdbc,5).daily(query);
                try {pool.submit(()->new TransactionTemplate(new DataSourceTransactionManager(jdbc.getDataSource())).executeWithoutResult(s->{
                    jdbc.update("UPDATE rpt.telemetry_daily_snapshot SET soh_pct_last=72 WHERE snapshot_date=? AND vehicle_id=4000000001 AND revision=2",DAY);
                    new PostgresDatasetRevisionWriter(jdbc).bump("telemetry_daily_snapshot",DAY);
                })).get(10,java.util.concurrent.TimeUnit.SECONDS);}catch(Exception ex){throw new RuntimeException(ex);}
                assertEquals(before,view.current(DAY));
                assertEquals(old,new PostgresTelemetryDayQueryAdapter(jdbc,5,day->view.current(day)!=null).daily(query));
            });
            assertNull(view.current(DAY));
            assertEquals(new PostgresTelemetryDayQueryAdapter(jdbc,5).daily(query),new PostgresTelemetryDayQueryAdapter(jdbc,5,day->view.current(day)!=null).daily(query));
        } finally {
            pool.shutdownNow();
            jdbc.update("UPDATE rpt.telemetry_daily_snapshot SET soh_pct_last=70 WHERE snapshot_date=? AND vehicle_id=4000000001 AND revision=2",DAY);
            bump("telemetry_daily_snapshot");
        }
    }
    @Test void parquetRoundTripHasTypedLatestScopedRowsAndLedgerManifest(@TempDir Path dir) throws Exception {
        var json=new ObjectMapper().findAndRegisterModules();
        var exporter=new TelemetryParquetExporter(jdbc,access,json);
        var m=exporter.export("telemetry_daily_snapshot",7002,ScopePath.parse("vn.xanh_ha_noi"),DAY,dir);
        assertEquals(6,m.rows());assertFalse(m.includeDescendants());assertNotNull(m.dataAsOf());assertTrue(m.revision()>0);
        String hiddenRun=jdbc.queryForObject("SELECT job_run_id::text FROM rpt.telemetry_daily_snapshot WHERE snapshot_date=? AND vehicle_id=4000000006 AND revision=2",String.class,DAY);
        assertFalse(m.jobRunIds().contains(hiddenRun));
        try(var duck=DriverManager.getConnection("jdbc:duckdb:");var st=duck.createStatement()) {
            String file=dir.resolve(m.file()).toString().replace("'","''");
            try(var rows=st.executeQuery("SELECT * FROM read_parquet('"+file+"') ORDER BY vehicle_id")) {
                assertEquals(Types.BIGINT,rows.getMetaData().getColumnType(2));
                assertEquals(Types.INTEGER,rows.getMetaData().getColumnType(4));
                int count=0;while(rows.next()) {
                    count++;
                    assertEquals("vn.xanh_ha_noi",rows.getString("owning_tenant_path"));
                    if(rows.getLong("vehicle_id")==4000000006L) {
                        assertNull(rows.getObject("telemetry_revision"));assertNull(rows.getObject("soh_pct_last"));
                        assertNull(rows.getObject("job_run_id"));assertEquals("MISSING",rows.getString("data_status"));
                    }
                }assertEquals(m.rows(),count);
            }
        }
        var manifest=json.readTree(dir.resolve(m.file().replace(".parquet",".manifest.json")).toFile());
        assertEquals(m.revision(),manifest.get("revision").asLong());assertEquals(10,manifest.get("columns").size());
        assertEquals(m.sha256(),HexFormat.of().formatHex(java.security.MessageDigest.getInstance("SHA-256").digest(Files.readAllBytes(dir.resolve(m.file())))));
        var rollup=exporter.export("telemetry_daily_rollup",7005,ScopePath.parse("vn.xanh_ha_noi"),DAY,dir);
        try(var duck=DriverManager.getConnection("jdbc:duckdb:");var st=duck.createStatement();
            var r=st.executeQuery("SELECT * FROM read_parquet('"+dir.resolve(rollup.file()).toString().replace("'","''")+"')")) {
            assertTrue(r.next());assertEquals(8,r.getLong("vehicles_total"));assertEquals(4,r.getLong("vehicles_missing"));assertFalse(r.next());
        }
    }
    @Test void exportRejectsUnauthorizedRebuildingAndUnknownDatasetWithoutFiles(@TempDir Path dir) throws Exception {
        var exporter=new TelemetryParquetExporter(jdbc,access,new ObjectMapper().findAndRegisterModules());
        assertThrows(ScopeAccessDeniedException.class,()->exporter.export("telemetry_daily_snapshot",7002,ScopePath.parse("us.company"),DAY,dir));
        assertThrows(IllegalArgumentException.class,()->exporter.export("request_log",7002,ScopePath.parse("vn.xanh_ha_noi"),DAY,dir));
        var id=UUID.randomUUID();jdbc.update("INSERT INTO ops.job_run_log(run_id,job_name,target_date,status,started_at) VALUES (?,'telemetry_daily_snapshot',?,'RUNNING',now())",id,DAY);
        try {
            assertNull(view.current(DAY));
            assertThrows(IllegalStateException.class,()->exporter.export("telemetry_daily_snapshot",7002,ScopePath.parse("vn.xanh_ha_noi"),DAY,dir));
        } finally {jdbc.update("DELETE FROM ops.job_run_log WHERE run_id=?",id);}
        try(var files=Files.list(dir)){assertEquals(0,files.count());}
    }
}
