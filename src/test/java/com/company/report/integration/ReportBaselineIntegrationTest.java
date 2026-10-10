package com.company.report.integration;

import org.flywaydb.core.Flyway;
import org.flywaydb.core.api.FlywayException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.containers.wait.strategy.Wait;
import org.testcontainers.utility.MountableFile;
import java.nio.file.*;
import java.time.Duration;
import java.util.*;
import java.util.jar.JarFile;
import static org.junit.jupiter.api.Assertions.*;

class ReportBaselineIntegrationTest {
    @TempDir Path legacy;
    private static final String SCHEMAS = "('identity','authz','biz','ops','telemetry','rpt')";
    private PostgreSQLContainer<?> database() {
        return new PostgreSQLContainer<>("postgres:15-alpine").withDatabaseName("report_baseline")
                .withUsername("b2b_portal").withPassword("test")
                .withNetworkMode(System.getenv().getOrDefault("W4_TEST_NETWORK", "bridge"));
    }
    private JdbcTemplate jdbc(String url, String user) {
        return new JdbcTemplate(new DriverManagerDataSource(url, user, "test"));
    }
    private GenericContainer<?> app(PostgreSQLContainer<?> db) {
        String network=System.getenv().getOrDefault("W4_TEST_NETWORK", "bridge");
        String host=db.getContainerInfo().getNetworkSettings().getNetworks().get(network).getIpAddress();
        return new GenericContainer<>("eclipse-temurin:17-jre").withNetworkMode(network).withExposedPorts(8080)
                .withCopyFileToContainer(MountableFile.forHostPath(Path.of("build/libs/report-service-0.0.1-SNAPSHOT.jar")),"/app.jar")
                .withEnv("DB_HOST",host).withEnv("DB_NAME",db.getDatabaseName())
                .withEnv("DB_USER","b2b_report").withEnv("DB_PASSWORD","test")
                .withEnv("JOBS_SCHEDULER_ENABLED","false")
                .withCommand("java","-Xmx192m","-jar","/app.jar")
                .waitingFor(Wait.forHttp("/health/ready").forPort(8080).withStartupTimeout(Duration.ofSeconds(90)));
    }
    private Flyway flyway(String url, String user) {
        return Flyway.configure().dataSource(url,user,"test").baselineOnMigrate(true).load();
    }
    private void reportUser(JdbcTemplate admin) {
        admin.execute("CREATE ROLE b2b_report LOGIN PASSWORD 'test' NOSUPERUSER NOCREATEDB NOCREATEROLE");
        admin.execute("GRANT CONNECT, CREATE ON DATABASE report_baseline TO b2b_report");
        admin.execute("GRANT USAGE, CREATE ON SCHEMA public TO b2b_report");
    }
    private void copyLegacy() throws Exception {
        try (var paths = Files.list(Path.of("src/main/resources/db/migration"))) {
            for (var p : paths.filter(p -> p.getFileName().toString().startsWith("V")).toList())
                Files.copy(p,legacy.resolve(p.getFileName()));
        }
    }
    private List<Map<String,Object>> roles(JdbcTemplate jdbc) {
        return jdbc.queryForList("SELECT rolname,rolsuper,rolcreaterole,rolcanlogin FROM pg_roles WHERE rolname LIKE 'portal_%' ORDER BY rolname");
    }
    @ParameterizedTest(name = "retry failed V1={0}") @ValueSource(booleans = {false,true})
    void limitedReportUserMigratesFreshOrFailedV1DatabaseWithoutChangingClusterRoles(boolean retry) throws Exception {
        try (var db = database()) {
            db.start(); var admin=jdbc(db.getJdbcUrl(),db.getUsername()); reportUser(admin);
            var report=jdbc(db.getJdbcUrl(),"b2b_report");
            if (retry) {
                for (String role : List.of("portal_app","portal_authz_reader","portal_casbin_writer","portal_casbin_loader"))
                    admin.execute("CREATE ROLE "+role+" NOLOGIN");
                copyLegacy();
                var original=Flyway.configure().dataSource(db.getJdbcUrl(),"b2b_report","test")
                        .locations("filesystem:"+legacy).target("1").load();
                var error=assertThrows(FlywayException.class,original::migrate);
                assertTrue(error.getMessage().contains("b2b_portal"),error.getMessage());
                assertEquals(0,report.queryForObject("SELECT count(*) FROM public.flyway_schema_history",Integer.class));
                assertEquals(0,report.queryForObject("SELECT count(*) FROM pg_namespace WHERE nspname IN "+SCHEMAS,Integer.class));
                assertEquals(List.of("plpgsql"),report.queryForList("SELECT extname FROM pg_extension",String.class));
            } else assertTrue(roles(admin).isEmpty());
            var beforeRoles=roles(admin);
            // Exercise Spring Boot's actual Flyway settings in the deployable jar, not only its API.
            try (var app=app(db)) { app.start(); }
            var f=flyway(db.getJdbcUrl(),"b2b_report"); f.validate();
            assertEquals(beforeRoles,roles(admin),"shared RDS roles must remain unchanged");
            assertFalse(report.queryForObject("SELECT rolsuper OR rolcreaterole OR rolcreatedb FROM pg_roles WHERE rolname=current_user",Boolean.class));
            assertEquals(0,report.queryForObject("SELECT count(*) FROM pg_auth_members WHERE member=(SELECT oid FROM pg_roles WHERE rolname=current_user)",Integer.class));
            assertEquals("SQL_BASELINE",report.queryForObject("SELECT type FROM public.flyway_schema_history WHERE version='1'",String.class));
            // Latest migration in the repo, not a fixed number: every new V<n> would otherwise break this test.
            int latest;
            try (var files=java.nio.file.Files.list(java.nio.file.Path.of("src/main/resources/db/migration"))) {
                latest=files.map(p -> p.getFileName().toString()).filter(n -> n.matches("V\\d+__.*\\.sql"))
                        .mapToInt(n -> Integer.parseInt(n.substring(1,n.indexOf("__")))).max().orElseThrow();
            }
            assertEquals(latest,report.queryForObject("SELECT max(version::int) FROM public.flyway_schema_history WHERE success",Integer.class));
            assertEquals(0,report.queryForObject("""
                    SELECT count(*) FROM pg_class c JOIN pg_namespace n ON n.oid=c.relnamespace
                    WHERE n.nspname IN ('identity','authz','biz','ops','telemetry','rpt')
                    AND pg_get_userbyid(c.relowner)<>'b2b_report'
                    """,Integer.class));
            assertEquals(0,report.queryForObject("SELECT count(*) FROM pg_policies WHERE policyname='ura_casbin_loader_select_policy'",Integer.class));
            assertEquals(0,f.migrate().migrationsExecuted);
            // The deployed jar must contain both B1 and the unchanged legacy V1.
            try (var jar=new JarFile("build/libs/report-service-0.0.1-SNAPSHOT.jar")) {
                for (String name : List.of("B1__source_schemas.sql","V1__source_schemas.sql")) {
                    try (var packaged=jar.getInputStream(jar.getJarEntry("BOOT-INF/classes/db/migration/"+name));
                         var resource=getClass().getResourceAsStream("/db/migration/"+name)) {
                        assertNotNull(resource); assertArrayEquals(resource.readAllBytes(),packaged.readAllBytes());
                    }
                }
            }
        }
    }
    private List<Map<String,Object>> columns(JdbcTemplate jdbc) {
        return jdbc.queryForList("""
                SELECT n.nspname,c.relname,c.relkind,a.attname,a.attnum,a.attnotnull,
                       format_type(a.atttypid,a.atttypmod) AS type,pg_get_expr(d.adbin,d.adrelid) AS default_expr
                FROM pg_class c JOIN pg_namespace n ON n.oid=c.relnamespace
                JOIN pg_attribute a ON a.attrelid=c.oid
                LEFT JOIN pg_attrdef d ON d.adrelid=c.oid AND d.adnum=a.attnum
                WHERE n.nspname IN ('identity','authz','biz','ops','telemetry','rpt')
                  AND a.attnum>0 AND NOT a.attisdropped
                ORDER BY n.nspname,c.relname,a.attnum
                """);
    }
    @Test void existingV1HistoryAndDataStayIntactAndBaselineKeepsColumnContracts() throws Exception {
        try (var db=database()) {
            db.start(); var admin=jdbc(db.getJdbcUrl(),db.getUsername()); reportUser(admin); copyLegacy();
            var original=Flyway.configure().dataSource(db.getJdbcUrl(),db.getUsername(),"test")
                    .locations("filesystem:"+legacy).load(); original.migrate();
            UUID event=UUID.randomUUID();
            admin.update("INSERT INTO ops.ingest_event(event_id,occurred_at,event_type,tenant_path,payload) VALUES (?,now(),'telemetry.ping','vn','{}')",event);
            var history=admin.queryForList("SELECT * FROM public.flyway_schema_history ORDER BY installed_rank");
            var data=admin.queryForList("SELECT * FROM ops.ingest_event WHERE event_id=?",event);
            var beforeRoles=roles(admin);
            var packaged=flyway(db.getJdbcUrl(),db.getUsername()); packaged.validate();
            assertEquals(0,packaged.migrate().migrationsExecuted);
            assertEquals(history,admin.queryForList("SELECT * FROM public.flyway_schema_history ORDER BY installed_rank"));
            assertEquals(data,admin.queryForList("SELECT * FROM ops.ingest_event WHERE event_id=?",event));
            assertEquals(beforeRoles,roles(admin));
            assertEquals("SQL",admin.queryForObject("SELECT type FROM public.flyway_schema_history WHERE version='1'",String.class));
            admin.execute("CREATE DATABASE neutral OWNER b2b_report");
            String neutral=db.getJdbcUrl().replace("/report_baseline","/neutral");
            flyway(neutral,"b2b_report").migrate();
            assertEquals(columns(admin),columns(jdbc(neutral,"b2b_report")),"B1 must preserve source/report column contracts");
        }
    }
}
