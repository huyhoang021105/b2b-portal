package com.company.report.integration;

import com.company.report.errorcase.adapter.out.PostgresErrorCaseCommands;
import com.company.report.errorcase.application.usecase.ErrorCaseCommandService;
import com.company.report.errorcase.domain.*;
import com.company.report.ingest.adapter.in.ErrorCaseReplayController;
import com.company.report.shared.adapter.in.web.OperatorCredentialFilter;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.*;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.testcontainers.containers.PostgreSQLContainer;
import java.time.*;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class ErrorCaseTenantMigrationTest {
    @Test void upgradesMixedV20CasesThenReplaysWithAuthorizationAndNoDuplicateCounts() throws Exception {
        try (var db = new PostgreSQLContainer<>("postgres:15-alpine").withDatabaseName("tenant_upgrade")
                .withUsername("b2b_portal").withPassword("test")
                .withNetworkMode(System.getenv().getOrDefault("W4_TEST_NETWORK","bridge"))) {
            db.start();
            Flyway.configure().dataSource(db.getJdbcUrl(),db.getUsername(),db.getPassword()).target("20").load().migrate();
            var jdbc = new JdbcTemplate(new DriverManagerDataSource(db.getJdbcUrl(),db.getUsername(),db.getPassword()));
            String fingerprint = ErrorCaseDetector.computeFingerprint("VEHICLE_COMMAND","relay","failed","job","1");
            jdbc.update("""
                    INSERT INTO ops.error_case(id,fingerprint,source,component,error_category,error_code,title,severity,
                        occurrence_count,first_seen_at,last_seen_at,tenant_path)
                    VALUES ('legacy',?,'VEHICLE_COMMAND','relay','VEHICLE_COMMAND','failed','failure','P1',2,
                        '2026-10-06T02:00Z','2026-10-06T02:01Z','vn.team')
                    """,fingerprint);
            for (String tenant : List.of("vn.team","vn.other")) {
                UUID id = UUID.randomUUID();
                jdbc.update("""
                        INSERT INTO ops.ingest_event(event_id,occurred_at,event_type,tenant_path,payload)
                        VALUES (?,'2026-10-06T02:00Z','ops.error',?::ltree,
                            '{"source":"VEHICLE_COMMAND","component":"relay","error_code":"failed","resource_type":"job","resource_id":"1","severity":"P1"}')
                        """,id,tenant);
                jdbc.update("INSERT INTO ops.error_case_event(event_id,case_id,disposition) VALUES (?,'legacy','APPLIED')",id);
                jdbc.update("""
                        INSERT INTO ops.error_case_audit(case_id,request_id,kind,actor,command_hash,after_state)
                        VALUES ('legacy',?,'EVENT','error-consumer','legacy','{}')
                        """,id);
            }
            UUID command = UUID.randomUUID();
            jdbc.update("""
                    INSERT INTO ops.error_case_command(request_id,case_id,command_hash,result_state)
                    VALUES (?,'legacy','legacy','{"occurrenceCount":2}')
                    """,command);
            Flyway.configure().dataSource(db.getJdbcUrl(),db.getUsername(),db.getPassword()).load().migrate();
            assertEquals(1,jdbc.queryForObject("SELECT occurrence_count FROM ops.error_case WHERE id='legacy'",Integer.class));
            assertEquals(1,jdbc.queryForObject("SELECT (result_state->>'occurrenceCount')::integer FROM ops.error_case_command WHERE request_id=?",Integer.class,command));
            assertEquals(1,jdbc.queryForObject("SELECT count(*) FROM ops.error_case_event WHERE disposition='FAILED' AND reason='TENANT_ISOLATION_REPAIR'",Integer.class));
            assertEquals(ErrorCaseDetector.computeFingerprint("vn.team","VEHICLE_COMMAND","relay","failed","job","1"),
                    jdbc.queryForObject("SELECT fingerprint FROM ops.error_case WHERE id='legacy'",String.class));
            var calendar = new BusinessCalendar(ZoneId.of("Asia/Ho_Chi_Minh"),EnumSet.range(DayOfWeek.MONDAY,DayOfWeek.FRIDAY),
                    List.of(new BusinessCalendar.Window(LocalTime.of(9,0),LocalTime.of(17,0))),Set.of());
            var sla = new ErrorCaseSla(Map.of(ErrorSeverity.P1,4,ErrorSeverity.P2,24,ErrorSeverity.P3,72),Map.of("vn",calendar));
            var json = new com.fasterxml.jackson.databind.ObjectMapper().findAndRegisterModules();
            var commands = new ErrorCaseCommandService(new PostgresErrorCaseCommands(jdbc,
                    new DataSourceTransactionManager(jdbc.getDataSource()),json),sla,Clock.systemUTC());
            var mvc = MockMvcBuilders.standaloneSetup(new ErrorCaseReplayController(Optional.of(jdbc),commands,json,3))
                    .addFilters(new OperatorCredentialFilter("error-token","backfill-token",json)).build();
            String path = "/internal/jobs/error-cases/replay";
            mvc.perform(post(path)).andExpect(status().isUnauthorized());
            mvc.perform(post(path).header("Authorization","Bearer error-token")).andExpect(status().isForbidden());
            mvc.perform(post(path).header("Authorization","Bearer backfill-token"))
                    .andExpect(status().isOk()).andExpect(jsonPath("$.handled").value(1));
            mvc.perform(post(path).header("Authorization","Bearer backfill-token"))
                    .andExpect(status().isOk()).andExpect(jsonPath("$.attempted").value(0));
            assertEquals(2,jdbc.queryForObject("SELECT count(*) FROM ops.error_case",Integer.class));
            assertEquals(2,jdbc.queryForObject("SELECT sum(occurrence_count) FROM ops.error_case",Integer.class));
            assertEquals(0,jdbc.queryForObject("""
                    SELECT count(*) FROM ops.error_case_event l JOIN ops.ingest_event e USING(event_id)
                    JOIN ops.error_case c ON c.id=l.case_id WHERE e.tenant_path IS DISTINCT FROM c.tenant_path
                    """,Integer.class));
            assertEquals(4,jdbc.queryForObject("SELECT count(*) FROM ops.error_case_audit",Integer.class));
            assertEquals(2,jdbc.queryForObject("SELECT count(*) FROM ops.error_case_audit WHERE kind='EVENT'",Integer.class));
        }
    }
}
