package com.company.report.ingest.adapter.out;

import com.company.report.errorcase.application.usecase.ErrorCaseCommandService;
import com.company.report.errorcase.domain.*;
import com.company.report.ingest.domain.*;
import com.fasterxml.jackson.databind.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;
import java.sql.Timestamp;

public class ErrorCaseEventConsumer {
    private final ErrorCaseCommandService commands;
    private final ObjectMapper json;
    private final JdbcTemplate jdbc;
    private final int retryLimit;
    private final TransactionTemplate failures;
    public ErrorCaseEventConsumer(ErrorCaseCommandService commands, ObjectMapper json, JdbcTemplate jdbc, int retryLimit) {
        if (retryLimit < 0) throw new IllegalArgumentException("outbox retry limit must be nonnegative");
        this.commands = commands; this.json = json; this.jdbc = jdbc; this.retryLimit = retryLimit;
        this.failures = new TransactionTemplate(new DataSourceTransactionManager(jdbc.getDataSource()));
        this.failures.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    }
    public void accept(IngestEvent event) {
        if (event.eventType() != EventType.OPS_ERROR) return;
        try { process(event); }
        catch (RuntimeException failure) {
            String reason = failure instanceof IllegalArgumentException ? "INVALID_ERROR_PAYLOAD"
                    : failure instanceof IllegalStateException ? "ERROR_CASE_CONFIGURATION"
                    : "ERROR_CASE_PERSISTENCE";
            failures.executeWithoutResult(status -> jdbc.update("""
                    INSERT INTO ops.error_case_event(event_id, disposition, reason) VALUES (?, 'FAILED', ?)
                    ON CONFLICT (event_id) DO UPDATE SET reason = EXCLUDED.reason, handled_at = clock_timestamp()
                    WHERE ops.error_case_event.disposition = 'FAILED'
                    """, event.eventId(), reason));
        }
    }
    private void process(IngestEvent event) {
        JsonNode p;
        try { p = json.readTree(event.payloadJson()); }
        catch (Exception e) { throw new IllegalArgumentException("invalid error event payload"); }
        String source = text(p,"source",50), component = text(p,"component",50), code = text(p,"error_code",100);
        String severity = text(p,"severity",10);
        JsonNode count = p.path("retry_count");
        if (!count.isMissingNode() && !count.isNull() && (!count.isIntegralNumber() || !count.canConvertToInt()))
            throw new IllegalArgumentException("retry_count must be an integer");
        Timestamp received = jdbc.queryForObject("SELECT created_at FROM ops.ingest_event WHERE event_id = ?", Timestamp.class, event.eventId());
        commands.accept(new ErrorOccurrence(event.eventId(), event.occurredAt(), received.toInstant(), event.tenantPath(),
                source, component, code, text(p,"resource_type",50), text(p,"resource_id",100),
                severity(severity), text(p,"status",20),
                count.isMissingNode() || count.isNull() ? null : count.intValue(), retryLimit));
    }
    private static ErrorSeverity severity(String value) {
        if (value == null) return ErrorSeverity.P2;
        try { return ErrorSeverity.valueOf(value); }
        catch (IllegalArgumentException ex) { throw new IllegalArgumentException("invalid severity"); }
    }
    private static String text(JsonNode node,String key,int max) {
        JsonNode value = node.path(key);
        if (value.isMissingNode() || value.isNull()) return null;
        if (!value.isTextual() || value.asText().length() > max) throw new IllegalArgumentException("invalid " + key);
        return value.asText();
    }
}
