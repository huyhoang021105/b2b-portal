package com.company.report.integration;

import org.junit.jupiter.api.*;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.*;
import org.springframework.jdbc.core.JdbcTemplate;
import java.nio.file.*;
import static org.junit.jupiter.api.Assertions.*;

@Testcontainers
class RequestDemoSeedIntegrationTest {
    @Container static final PostgreSQLContainer<?> DB=new PostgreSQLContainer<>("postgres:15-alpine")
            .withUsername("b2b_portal").withPassword("test")
            .withNetworkMode(System.getenv().getOrDefault("W4_TEST_NETWORK","bridge"));
    private static JdbcTemplate jdbc;
    @BeforeAll static void migrate() throws Exception {
        jdbc=MockFleetEvents.migrate(DB);
        DB.copyFileToContainer(org.testcontainers.utility.MountableFile.forHostPath(Path.of("bench/seed_request_log_demo.sql")),"/tmp/request-demo.sql");
    }
    private org.testcontainers.containers.Container.ExecResult seed(String from,String to,String scope) throws Exception {
        return DB.execInContainer("psql","-X","-U",DB.getUsername(),"-d",DB.getDatabaseName(),"-v","from_date="+from,
                "-v","to_date="+to,"-v","scope_path="+scope,"-f","/tmp/request-demo.sql");
    }
    @Test void demoSeedIsScopedIdempotentAndDoesNotChangeExistingRequests() throws Exception {
        jdbc.update("INSERT INTO ops.request_log(occurred_at,country_code,tenant_path,request_id,http_method,route_template,http_status,duration_ms,outcome,component) VALUES ('2026-10-11T00:00:00Z','vn','vn',gen_random_uuid(),'GET','/real',200,5,'SUCCESS','real-existing')");
        var result=seed("2026-08-24","2026-09-22","vn.xanh_ha_noi");assertEquals(0,result.getExitCode(),result.getStderr());
        long tenants=jdbc.queryForObject("SELECT count(*) FROM rpt.dim_tenant WHERE tenant_path <@ 'vn.xanh_ha_noi'::ltree",Long.class);
        long expected=30*480*tenants;
        assertEquals(expected,jdbc.queryForObject("SELECT count(*) FROM ops.request_log WHERE component='demo-request-log'",Long.class));
        assertEquals(4,jdbc.queryForObject("SELECT count(DISTINCT outcome) FROM ops.request_log WHERE component='demo-request-log'",Integer.class));
        assertEquals(0,jdbc.queryForObject("SELECT count(*) FROM ops.request_log WHERE component='demo-request-log' AND (NOT (tenant_path <@ 'vn.xanh_ha_noi'::ltree) OR occurred_at < '2026-08-24T00:00:00+07' OR occurred_at >= '2026-09-23T00:00:00+07')",Integer.class));
        assertEquals(0,seed("2026-08-24","2026-09-22","vn.xanh_ha_noi").getExitCode());
        assertEquals(expected,jdbc.queryForObject("SELECT count(DISTINCT request_id) FROM ops.request_log WHERE component='demo-request-log'",Long.class));
        assertEquals(expected+1,jdbc.queryForObject("SELECT count(*) FROM ops.request_log",Long.class));
        assertEquals(1,jdbc.queryForObject("SELECT count(*) FROM ops.request_log WHERE component='real-existing' AND duration_ms=5",Integer.class));
        var workers=java.util.concurrent.Executors.newFixedThreadPool(2);
        try {
            var a=workers.submit(()->seed("2026-10-12","2026-10-12","vn.xanh_ha_noi.cau_giay"));
            var b=workers.submit(()->seed("2026-10-12","2026-10-12","vn.xanh_ha_noi.cau_giay"));
            assertEquals(0,a.get(15,java.util.concurrent.TimeUnit.SECONDS).getExitCode());
            assertEquals(0,b.get(15,java.util.concurrent.TimeUnit.SECONDS).getExitCode());
            assertEquals(480,jdbc.queryForObject("SELECT count(*) FROM ops.request_log WHERE component='demo-request-log' AND occurred_at >= '2026-10-12T00:00:00+07' AND occurred_at < '2026-10-13T00:00:00+07'",Integer.class));
        } finally { workers.shutdownNow(); }
    }
    @Test void invalidRangesAndMissingScopeFailBeforeWriting() throws Exception {
        long before=jdbc.queryForObject("SELECT count(*) FROM ops.request_log",Long.class);
        assertNotEquals(0,seed("2026-08-24","2026-09-24","vn").getExitCode());
        assertNotEquals(0,seed("2026-09-23","2026-09-22","vn").getExitCode());
        assertNotEquals(0,seed("2026-09-22","2026-09-22","vn.does_not_exist").getExitCode());
        assertEquals(before,jdbc.queryForObject("SELECT count(*) FROM ops.request_log",Long.class));
    }
}
