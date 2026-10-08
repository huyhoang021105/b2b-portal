package com.company.report.integration;

import com.company.report.errorcase.adapter.out.*;
import com.company.report.errorcase.application.usecase.ErrorCaseCommandService;
import com.company.report.errorcase.domain.*;
import com.company.report.ingest.adapter.out.*;
import com.company.report.ingest.domain.*;
import com.fasterxml.jackson.databind.*;
import org.junit.jupiter.api.*;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.*;
import java.time.*;
import java.util.*;
import java.util.concurrent.*;
import static org.junit.jupiter.api.Assertions.*;

@Testcontainers
class ErrorCaseOperationsIntegrationTest {
    @Container static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:15-alpine")
            .withDatabaseName("case_test").withUsername("b2b_portal").withPassword("test")
            .withNetworkMode(System.getenv().getOrDefault("W4_TEST_NETWORK","bridge"));
    private JdbcTemplate jdbc;
    private ErrorCaseCommandService service;
    private PostgresIngestEventRepositoryAdapter ingest;
    private PostgresErrorCaseRepositoryAdapter query;
    private ErrorCaseSla sla;
    @BeforeEach void setUp() {
        jdbc = MockFleetEvents.migrate(POSTGRES);
        jdbc.execute("TRUNCATE ops.error_case_command, ops.error_case_audit, ops.error_case_event, ops.error_case, ops.ingest_event CASCADE");
        var calendar = new BusinessCalendar(ZoneId.of("Asia/Ho_Chi_Minh"),EnumSet.range(DayOfWeek.MONDAY,DayOfWeek.FRIDAY),
                List.of(new BusinessCalendar.Window(LocalTime.of(9,0),LocalTime.of(12,0)),
                        new BusinessCalendar.Window(LocalTime.of(13,0),LocalTime.of(17,0))),Set.of());
        sla = new ErrorCaseSla(Map.of(ErrorSeverity.P1,4,ErrorSeverity.P2,24,ErrorSeverity.P3,72),Map.of("vn",calendar));
        ObjectMapper json = new ObjectMapper().findAndRegisterModules();
        service = new ErrorCaseCommandService(new PostgresErrorCaseCommands(jdbc,
                new DataSourceTransactionManager(jdbc.getDataSource()),json),sla,Clock.systemUTC());
        ingest = new PostgresIngestEventRepositoryAdapter(jdbc,new ErrorCaseEventConsumer(service,json,jdbc,3)::accept);
        query = new PostgresErrorCaseRepositoryAdapter(jdbc);
    }
    private IngestEvent event(String source,String extra) {
        return new IngestEvent(UUID.randomUUID(),Instant.parse("2026-10-06T02:00:00Z"),EventType.OPS_ERROR,"vn.team",
                "{\"source\":\"" + source + "\",\"component\":\"relay\",\"error_code\":\"failed\",\"resource_type\":\"job\",\"resource_id\":\"1\",\"severity\":\"P1\"" + extra + "}");
    }
    private ErrorCaseChange change(ErrorCaseStatus status) {
        return new ErrorCaseChange(status,false,null,false,null,UUID.randomUUID(),"operator","trace-case-test");
    }
    private int count(String table) { return jdbc.queryForObject("SELECT count(*) FROM ops." + table,Integer.class); }
    @Test void ingestReplayAndReopenPreserveHistoryAndCachedCommandResult() {
        var e = event("VEHICLE_COMMAND",""); assertTrue(ingest.save(e)); assertFalse(ingest.save(e));
        assertTrue(ingest.save(event("VEHICLE_COMMAND",",\"correlation_id\":\"different\"")));
        var before = query.findAll().get(0);
        assertEquals(2,before.getOccurrenceCount()); assertEquals(2,count("error_case_event"));
        var close = change(ErrorCaseStatus.RESOLVED);
        var closed = service.update(before.getId(),close);
        assertEquals("operator",closed.getResolvedBy()); assertEquals(before.getDueAt(),closed.getDueAt());
        assertFalse(ingest.save(e)); assertEquals(ErrorCaseStatus.RESOLVED,query.findAll().get(0).getStatus());
        var later = event("VEHICLE_COMMAND",""); assertTrue(ingest.save(later));
        var reopened = query.findAll().get(0);
        assertEquals(before.getId(),reopened.getId()); assertEquals(3,reopened.getOccurrenceCount());
        assertEquals(ErrorCaseStatus.REOPENED,reopened.getStatus()); assertEquals(before.getFirstSeenAt(),reopened.getFirstSeenAt());
        assertNull(reopened.getResolvedAt());
        var received = jdbc.queryForObject("SELECT created_at FROM ops.ingest_event WHERE event_id = ?",java.sql.Timestamp.class,later.eventId()).toInstant();
        assertEquals(sla.dueAt("vn.team",ErrorSeverity.P1,received),reopened.getDueAt());
        assertEquals(ErrorCaseStatus.RESOLVED,service.update(before.getId(),close).getStatus());
        assertEquals(ErrorCaseStatus.REOPENED,query.findAll().get(0).getStatus());
        assertEquals(4,count("error_case_audit"));
    }
    @Test void noOpDedupAndConcurrentCommandsAreAtomic() throws Exception {
        ingest.save(event("VEHICLE_COMMAND","")); var c = query.findAll().get(0);
        var noop = change(ErrorCaseStatus.NEW); service.update(c.getId(),noop); service.update(c.getId(),noop);
        assertEquals(1,count("error_case_audit")); assertEquals(1,count("error_case_command"));
        var ack = new ErrorCaseChange(ErrorCaseStatus.ACKNOWLEDGED,true,"oncall",true,"investigating",UUID.randomUUID(),"operator","trace-case-test");
        ExecutorService pool = Executors.newFixedThreadPool(8);
        try {
            var tasks = new ArrayList<Callable<ErrorCase>>();
            for (int i = 0; i < 16; i++) tasks.add(() -> service.update(c.getId(),ack));
            for (var result : pool.invokeAll(tasks)) assertEquals("oncall",result.get().getAssigneeUserId());
        } finally { pool.shutdownNow(); }
        assertEquals(2,count("error_case_audit")); assertEquals(2,count("error_case_command"));
        var conflicting = new ErrorCaseChange(ErrorCaseStatus.IN_PROGRESS,false,null,false,null,ack.requestId(),"operator",ack.traceId());
        assertThrows(CaseConflictException.class,() -> service.update(c.getId(),conflicting));
        var clear = new ErrorCaseChange(ErrorCaseStatus.ACKNOWLEDGED,true,null,true,null,UUID.randomUUID(),"operator","trace-case-test");
        service.update(c.getId(),clear);
        assertNull(query.findAll().get(0).getAssigneeUserId()); assertNull(query.findAll().get(0).getResolutionNote());
    }
    @Test void auditFailureRollsBackCaseCommandButKeepsRawForRetry() {
        ingest.save(event("VEHICLE_COMMAND","")); var c = query.findAll().get(0);
        jdbc.execute("CREATE FUNCTION ops.reject_case_audit() RETURNS trigger LANGUAGE plpgsql AS $$ BEGIN RAISE EXCEPTION 'audit unavailable'; END $$");
        jdbc.execute("CREATE TRIGGER reject_case_audit BEFORE INSERT ON ops.error_case_audit FOR EACH ROW EXECUTE FUNCTION ops.reject_case_audit()");
        try {
            assertThrows(DataAccessException.class,() -> service.update(c.getId(),change(ErrorCaseStatus.ACKNOWLEDGED)));
            assertEquals(ErrorCaseStatus.NEW,query.findAll().get(0).getStatus()); assertEquals(0,count("error_case_command"));
            var retry = event("VEHICLE_COMMAND","");
            assertTrue(ingest.save(retry));
            assertEquals(1,query.findAll().get(0).getOccurrenceCount());
            assertEquals(2,count("ingest_event")); assertEquals(2,count("error_case_event"));
            assertEquals("FAILED",jdbc.queryForObject("SELECT disposition FROM ops.error_case_event WHERE event_id = ?",String.class,retry.eventId()));
            jdbc.execute("ALTER TABLE ops.error_case_audit DISABLE TRIGGER reject_case_audit");
            assertFalse(ingest.save(retry)); assertFalse(ingest.save(retry));
            assertEquals(2,query.findAll().get(0).getOccurrenceCount()); assertEquals(2,count("error_case_audit"));
        } finally {
            jdbc.execute("DROP TRIGGER reject_case_audit ON ops.error_case_audit");
            jdbc.execute("DROP FUNCTION ops.reject_case_audit()");
        }
    }
    @Test void outboxRequiresFailedStatusAndStrictlyExceededRetryLimit() {
        for (int retries : new int[]{2,3}) ingest.save(event("OUTBOX_EVENT",",\"status\":\"FAILED\",\"retry_count\":" + retries));
        ingest.save(event("OUTBOX_EVENT",",\"status\":\"SUCCEEDED\",\"retry_count\":4"));
        ingest.save(event("OUTBOX_EVENT","")); assertEquals(0,count("error_case"));
        var exhausted = event("OUTBOX_EVENT",",\"status\":\"failed\",\"retry_count\":4");
        assertTrue(ingest.save(exhausted)); assertFalse(ingest.save(exhausted));
        assertEquals(1,count("error_case")); assertEquals(1,query.findAll().get(0).getOccurrenceCount());
        assertEquals(4,jdbc.queryForObject("SELECT count(*) FROM ops.error_case_event WHERE disposition = 'IGNORED'",Integer.class));
    }
    @Test void concurrentOccurrencesProduceOneCaseWithoutLosingCounts() throws Exception {
        ExecutorService pool = Executors.newFixedThreadPool(8);
        try {
            var tasks = new ArrayList<Callable<Boolean>>();
            for (int i = 0; i < 20; i++) {
                var original = event("VEHICLE_COMMAND","");
                var e = new IngestEvent(original.eventId(),original.occurredAt(),original.eventType(),
                        i % 2 == 0 ? "vn.team" : "vn.other",original.payloadJson());
                tasks.add(() -> ingest.save(e));
            }
            for (var result : pool.invokeAll(tasks)) assertTrue(result.get());
        } finally { pool.shutdownNow(); }
        assertEquals(2,count("error_case")); query.findAll().forEach(c -> assertEquals(10,c.getOccurrenceCount()));
        assertEquals(20,count("error_case_event")); assertEquals(20,count("error_case_audit"));
    }
    @Test void invalidPayloadAndMissingTenantCalendarAreRetainedWithSanitizedFailureReasons() {
        var bad = event("OUTBOX_EVENT",",\"retry_count\":2.5");
        assertTrue(ingest.save(bad));
        var severity = event("VEHICLE_COMMAND",",\"severity\":\"SECRET123\"");
        assertTrue(ingest.save(severity));
        var valid = event("VEHICLE_COMMAND","");
        var noCalendar = new IngestEvent(valid.eventId(),valid.occurredAt(),valid.eventType(),"unknown.team",valid.payloadJson());
        assertTrue(ingest.save(noCalendar));
        var numericResource = event("VEHICLE_COMMAND",",\"resource_id\":42"); assertTrue(ingest.save(numericResource));
        assertEquals(4,count("ingest_event")); assertEquals(4,count("error_case_event")); assertEquals(0,count("error_case"));
        assertEquals(3,jdbc.queryForObject("SELECT count(*) FROM ops.error_case_event WHERE disposition='FAILED' AND reason='INVALID_ERROR_PAYLOAD'",Integer.class));
        assertEquals("ERROR_CASE_CONFIGURATION",jdbc.queryForObject("SELECT reason FROM ops.error_case_event WHERE event_id=?",String.class,noCalendar.eventId()));
    }
    @Test void separatesTenantsAndPromotesSeverityWithoutExtendingSla() throws Exception {
        var p3 = event("VEHICLE_COMMAND",",\"severity\":\"P3\""); ingest.save(p3);
        var before = query.findAll().get(0);
        var other = new IngestEvent(UUID.randomUUID(),p3.occurredAt(),p3.eventType(),"vn.other",p3.payloadJson());
        assertTrue(ingest.save(other)); assertEquals(2,count("error_case"));
        var p1 = event("VEHICLE_COMMAND",""); ingest.save(p1); assertFalse(ingest.save(p1));
        var promoted = query.findAll().stream().filter(c -> c.getTenantPath().equals("vn.team")).findFirst().orElseThrow();
        assertEquals(before.getId(),promoted.getId()); assertEquals(2,promoted.getOccurrenceCount());
        assertEquals(ErrorSeverity.P1,promoted.getSeverity()); assertTrue(promoted.getDueAt().isBefore(before.getDueAt()));
        assertEquals(sla.dueAt("vn.team",ErrorSeverity.P1,p3.occurredAt()),promoted.getDueAt());
        // A duplicate with a different tenant, payload and type must replay the canonical stored event.
        assertFalse(ingest.save(new IngestEvent(p3.eventId(),p3.occurredAt(),EventType.TELEMETRY_PING,"vn.other","{}")));
        assertEquals(2,count("error_case")); assertEquals(3,count("error_case_audit"));
        assertEquals(1,jdbc.queryForObject("SELECT occurrence_count FROM ops.error_case WHERE tenant_path='vn.other'::ltree",Integer.class));
    }
    @Test void callerRollbackDoesNotUndoCommittedRawOrCaseProcessing() {
        var outer = new org.springframework.transaction.support.TransactionTemplate(new DataSourceTransactionManager(jdbc.getDataSource()));
        var e = event("VEHICLE_COMMAND","");
        outer.executeWithoutResult(status -> { assertTrue(ingest.save(e)); status.setRollbackOnly(); });
        assertEquals(1,count("ingest_event")); assertEquals(1,count("error_case_event")); assertEquals(1,count("error_case_audit"));
        assertFalse(ingest.save(e)); assertEquals(1,query.findAll().get(0).getOccurrenceCount());
    }
}
