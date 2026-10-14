package com.company.report.errorcase.adapter.out;

import com.company.report.errorcase.application.port.ErrorCaseCommandRepository;
import com.company.report.errorcase.domain.*;
import com.fasterxml.jackson.databind.*;
import com.company.report.access.application.usecase.PermissionChecker;
import com.company.report.access.application.usecase.ReportAccessService;
import com.company.report.access.domain.PermissionDeniedException;
import com.company.report.shared.ScopePath;
import com.company.report.shared.adapter.out.PostgresDatasetRevisionWriter;
import com.company.report.shared.adapter.out.ReportQueryTimeout;
import com.company.report.shared.application.OperationsUnavailableException;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.transaction.TransactionException;
import java.util.function.Consumer;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.*;

public class PostgresErrorCaseCommands implements ErrorCaseCommandRepository {
    private static final String COLUMNS = "id, fingerprint, source, component, error_code, severity, status, "
            + "occurrence_count, first_seen_at, last_seen_at, tenant_path::text, assignee_user_id, "
            + "resolution_note, due_at, resolved_at, resolved_by";
    private final JdbcTemplate jdbc;
    private final TransactionTemplate tx;
    private final ObjectMapper json;
    private final ReportAccessService access;
    private final PermissionChecker permissions;
    private final PostgresDatasetRevisionWriter revisions;
    public PostgresErrorCaseCommands(JdbcTemplate jdbc, PlatformTransactionManager manager, ObjectMapper json) {
        this(jdbc, manager, json, null, null);
    }
    public PostgresErrorCaseCommands(JdbcTemplate jdbc, PlatformTransactionManager manager, ObjectMapper json,
            ReportAccessService access, PermissionChecker permissions) {
        this.access = access; this.permissions = permissions;
        this.revisions = new PostgresDatasetRevisionWriter(jdbc);
        this.jdbc = jdbc; this.tx = new TransactionTemplate(manager); this.json = json.copy().disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS)
                .setPropertyNamingStrategy(PropertyNamingStrategies.LOWER_CAMEL_CASE);
        this.tx.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        this.tx.setIsolationLevel(TransactionDefinition.ISOLATION_READ_COMMITTED);
    }
    @Override public ErrorCase update(String id, ErrorCaseChange change, Instant now) {
        return update(id, change, now, null);
    }
    @Override public ErrorCase updateAuthorized(String id, ErrorCaseChange change, Instant now, long caller, ScopePath scope) {
        if (access == null || permissions == null) throw new OperationsUnavailableException();
        try {
            return ReportQueryTimeout.run(() -> update(id, change, now, before -> {
                ScopePath tenant = before.getTenantPath() == null ? null : ScopePath.parse(before.getTenantPath());
                if (tenant == null || !access.filterFor(caller, scope).covers(tenant)) throw new PermissionDeniedException();
                permissions.require(caller, PermissionChecker.ERROR_CASE_WRITE, tenant);
            }));
        } catch (DataAccessResourceFailureException | TransactionException ex) {
            throw new OperationsUnavailableException("action list write database unavailable, retry later");
        }
    }
    private ErrorCase update(String id, ErrorCaseChange change, Instant now, Consumer<ErrorCase> authorize) {
        String hash = hash(encode(Arrays.asList(id, change.status(), change.assigneeSpecified(), change.assignee(),
                change.noteSpecified(), change.note(), change.actor())));
        return tx.execute(status -> {
            if (authorize != null) jdbc.execute("SET LOCAL statement_timeout = '5s'");
            lock("command:" + change.requestId());
            // Recheck current case and grants even for an idempotent retry. Never return a saved result before authorization.
            ErrorCase locked = authorize == null ? null : lockCase(id);
            if (authorize != null) authorize.accept(locked);
            var prior = jdbc.queryForList("SELECT command_hash, result_state::text FROM ops.error_case_command WHERE request_id = ?", change.requestId());
            if (!prior.isEmpty()) {
                if (!hash.equals(prior.get(0).get("command_hash"))) throw new CaseConflictException("request ID was used with another command");
                var result = restore((String) prior.get(0).get("result_state"));
                if (authorize != null) authorize.accept(result);
                return result;
            }
            ErrorCase before = locked == null ? lockCase(id) : locked, after = before.apply(change, now);
            String result = encode(after);
            boolean changed = !encode(before).equals(result);
            if (changed) {
                save(after, null);
                audit(before, after, change.requestId(), "COMMAND", change.actor(), change.traceId(), hash);
            }
            jdbc.update("INSERT INTO ops.error_case_command(request_id, case_id, command_hash, result_state) VALUES (?, ?, ?, ?::jsonb)",
                    change.requestId(), id, hash, result);
            if (changed) revisions.bump(ActionListDataset.NAME, ActionListDataset.PARTITION);
            return after;
        });
    }
    @Override public boolean accept(ErrorOccurrence event, ErrorCaseSla sla) {
        return Boolean.TRUE.equals(tx.execute(status -> {
            int inserted = jdbc.update("""
                    INSERT INTO ops.error_case_event(event_id, disposition) VALUES (?, ?)
                    ON CONFLICT (event_id) DO UPDATE SET disposition = EXCLUDED.disposition,
                        reason = NULL, handled_at = clock_timestamp()
                    WHERE ops.error_case_event.disposition = 'FAILED'
                    """,
                    event.eventId(), event.actionable() ? "APPLIED" : "IGNORED");
            if (inserted == 0 || !event.actionable()) return false;
            lock("fingerprint:" + event.fingerprint());
            var rows = jdbc.query("SELECT " + COLUMNS + " FROM ops.error_case WHERE tenant_path = ?::ltree AND fingerprint = ? "
                    + "ORDER BY (status NOT IN ('RESOLVED','WONT_FIX')) DESC, last_seen_at DESC, id DESC LIMIT 1 FOR UPDATE",
                    PostgresErrorCaseRepositoryAdapter.ROW_MAPPER, event.tenantPath(), event.fingerprint());
            ErrorCase before = rows.isEmpty() ? null : rows.get(0);
            ErrorCase after = ErrorCaseDetector.apply(before, event);
            String tenant = before != null && before.getTenantPath() != null ? before.getTenantPath() : event.tenantPath();
            Instant deadline = before == null || before.getDueAt() == null || before.getStatus().isClosed()
                    ? sla.dueAt(tenant, after.getSeverity(), before != null && before.getStatus().isClosed()
                        ? event.receivedAt() : after.getFirstSeenAt()) : before.getDueAt();
            if (before != null && !before.getStatus().isClosed() && before.getSeverity() != after.getSeverity())
                deadline = deadline.isBefore(sla.dueAt(tenant, after.getSeverity(), after.getFirstSeenAt()))
                        ? deadline : sla.dueAt(tenant, after.getSeverity(), after.getFirstSeenAt());
            after = after.withSla(tenant, deadline);
            save(after, event);
            jdbc.update("UPDATE ops.error_case_event SET case_id = ? WHERE event_id = ?", after.getId(), event.eventId());
            boolean repairing = jdbc.queryForObject("SELECT count(*) FROM ops.error_case_audit WHERE kind='EVENT' AND request_id=?",
                    Integer.class, event.eventId()) > 0;
            audit(before, after, event.eventId(), repairing ? "REPAIR" : "EVENT", "error-consumer", null, hash(event.eventId().toString()));
            revisions.bump(ActionListDataset.NAME, ActionListDataset.PARTITION);
            return true;
        }));
    }
    private ErrorCase lockCase(String id) {
        var rows = jdbc.query("SELECT " + COLUMNS + " FROM ops.error_case WHERE id = ? FOR UPDATE",
                PostgresErrorCaseRepositoryAdapter.ROW_MAPPER, id);
        if (rows.isEmpty()) throw new CaseNotFoundException();
        return rows.get(0);
    }
    private void lock(String key) { jdbc.queryForObject("SELECT pg_advisory_xact_lock(hashtextextended(?, 0))", Object.class, key); }
    private void save(ErrorCase c, ErrorOccurrence event) {
        jdbc.update("""
            INSERT INTO ops.error_case(id, fingerprint, source, component, error_category, error_code, title,
                severity, status, occurrence_count, first_seen_at, last_seen_at, tenant_path, assignee_user_id,
                resolution_note, due_at, resolved_at, resolved_by, resource_type, resource_id)
            VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?::ltree, ?, ?, ?, ?, ?, ?, ?)
            ON CONFLICT (id) DO UPDATE SET status = EXCLUDED.status, severity = EXCLUDED.severity,
                occurrence_count = EXCLUDED.occurrence_count,
                first_seen_at = EXCLUDED.first_seen_at, last_seen_at = EXCLUDED.last_seen_at,
                tenant_path = EXCLUDED.tenant_path, assignee_user_id = EXCLUDED.assignee_user_id,
                assigned_at = CASE WHEN ops.error_case.assignee_user_id IS DISTINCT FROM EXCLUDED.assignee_user_id
                    THEN CASE WHEN EXCLUDED.assignee_user_id IS NULL THEN NULL ELSE clock_timestamp() END
                    ELSE ops.error_case.assigned_at END,
                resolution_note = EXCLUDED.resolution_note, due_at = EXCLUDED.due_at,
                resolved_at = EXCLUDED.resolved_at, resolved_by = EXCLUDED.resolved_by, updated_at = clock_timestamp()
            """, c.getId(), c.getFingerprint(), c.getSource(), c.getComponent(), c.getSource().toUpperCase(Locale.ROOT),
                c.getErrorCode(), c.getErrorCode() + " in " + c.getComponent(), c.getSeverity().name(), c.getStatus().name(),
                Math.toIntExact(c.getOccurrenceCount()), Timestamp.from(c.getFirstSeenAt()), Timestamp.from(c.getLastSeenAt()),
                c.getTenantPath(), c.getAssigneeUserId(), c.getResolutionNote(), timestamp(c.getDueAt()), timestamp(c.getResolvedAt()),
                c.getResolvedBy(), event == null ? null : event.resourceType(), event == null ? null : event.resourceId());
    }
    private void audit(ErrorCase before, ErrorCase after, UUID request, String kind, String actor, String trace, String hash) {
        jdbc.update("""
            INSERT INTO ops.error_case_audit(case_id, request_id, kind, actor, trace_id, command_hash, before_state, after_state)
            VALUES (?, ?, ?, ?, ?, ?, ?::jsonb, ?::jsonb)
            """, after.getId(), request, kind, actor, trace, hash, before == null ? null : encode(before), encode(after));
    }
    private String encode(Object value) {
        try { return json.writeValueAsString(value); }
        catch (Exception e) { throw new IllegalStateException("cannot encode case state", e); }
    }
    private static String hash(String value) {
        try { return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8))); }
        catch (Exception e) { throw new IllegalStateException("cannot hash command", e); }
    }
    private ErrorCase restore(String value) {
        try {
            JsonNode n = json.readTree(value);
            return new ErrorCase(text(n,"id"), text(n,"fingerprint"), text(n,"source"), text(n,"component"), text(n,"errorCode"),
                    ErrorSeverity.valueOf(text(n,"severity")), ErrorCaseStatus.valueOf(text(n,"status")), n.get("occurrenceCount").asLong(),
                    instant(n,"firstSeenAt"), instant(n,"lastSeenAt"), text(n,"tenantPath"), text(n,"assigneeUserId"),
                    text(n,"resolutionNote"), instant(n,"dueAt"), instant(n,"resolvedAt"), text(n,"resolvedBy"));
        } catch (Exception e) { throw new IllegalStateException("cannot read command result", e); }
    }
    private static String text(JsonNode n, String key) { return n.path(key).isNull() || n.path(key).isMissingNode() ? null : n.get(key).asText(); }
    private static Instant instant(JsonNode n, String key) { String value = text(n,key); return value == null ? null : Instant.parse(value); }
    private static Timestamp timestamp(Instant value) { return value == null ? null : Timestamp.from(value); }
}
