package com.company.report.ingest.adapter.in;

import com.company.report.ingest.adapter.out.ErrorCaseEventConsumer;
import com.company.report.ingest.domain.*;
import com.company.report.shared.adapter.in.web.OperatorCredentialFilter;
import com.company.report.shared.application.OperationsUnavailableException;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.*;
import org.springframework.beans.factory.annotation.Value;
import com.company.report.errorcase.application.usecase.ErrorCaseCommandService;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.*;

@RestController
public class ErrorCaseReplayController {
    private final Optional<JdbcTemplate> database;
    private final ErrorCaseCommandService commands;
    private final ObjectMapper json;
    private final int retryLimit;
    public ErrorCaseReplayController(Optional<JdbcTemplate> database, ErrorCaseCommandService commands,
            ObjectMapper json, @Value("${error-cases.outbox-retry-limit:3}") int retryLimit) {
        this.database = database; this.commands = commands; this.json = json; this.retryLimit = retryLimit;
    }
    @PostMapping("/internal/jobs/error-cases/replay")
    public Map<String, Integer> replay(@RequestParam(defaultValue = "1000") int limit, HttpServletRequest request) {
        OperatorCredentialFilter.requireActor(request, false);
        if (limit < 1 || limit > 1000) throw new IllegalArgumentException("limit must be between 1 and 1000");
        JdbcTemplate jdbc = database.orElseThrow(OperationsUnavailableException::new);
        var pending = jdbc.query("""
                SELECT e.event_id, e.occurred_at, e.tenant_path::text, e.payload::text
                FROM ops.ingest_event e LEFT JOIN ops.error_case_event l USING(event_id)
                WHERE e.event_type = 'ops.error' AND (l.event_id IS NULL OR l.disposition = 'FAILED')
                ORDER BY l.handled_at NULLS FIRST, e.created_at, e.event_id LIMIT ?
                """, (row, index) -> new IngestEvent(row.getObject("event_id", UUID.class),
                    row.getTimestamp("occurred_at").toInstant(), EventType.OPS_ERROR,
                    row.getString("tenant_path"), row.getString("payload")), limit);
        var consumer = new ErrorCaseEventConsumer(commands, json, jdbc, retryLimit);
        pending.forEach(consumer::accept);
        int failed = pending.stream().mapToInt(e -> jdbc.queryForObject(
                "SELECT count(*) FROM ops.error_case_event WHERE event_id = ? AND disposition = 'FAILED'",
                Integer.class, e.eventId())).sum();
        return Map.of("attempted", pending.size(), "failed", failed, "handled", pending.size() - failed);
    }
}
