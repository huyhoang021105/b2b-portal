package com.company.report.errorcase.adapter.out;

import com.company.report.errorcase.application.port.ActionListQueryPort;
import com.company.report.errorcase.domain.*;
import com.company.report.shared.adapter.out.ReportQueryTimeout;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import java.sql.Timestamp;
import java.sql.Types;
import java.util.List;

public class PostgresActionListQueryAdapter implements ActionListQueryPort {
    private static final String SELECT = """
            SELECT id, fingerprint, source, component, error_code, severity, status,
                occurrence_count, first_seen_at, last_seen_at, tenant_path::text, assignee_user_id,
                resolution_note, due_at, resolved_at, resolved_by
            FROM ops.error_case WHERE tenant_path
            """;
    private final NamedParameterJdbcTemplate jdbc;

    public PostgresActionListQueryAdapter(JdbcTemplate source, int timeoutSeconds) {
        if (timeoutSeconds < 1) throw new IllegalArgumentException("timeout must be positive");
        jdbc = ReportQueryTimeout.jdbc(source, timeoutSeconds);
    }

    @Override public List<ErrorCase> page(ActionListQuery query, ActionListPosition after, int limit) {
        if (limit < 1 || limit > 201) throw new IllegalArgumentException("query limit must be 1..201");
        if (after != null && after.sort() != query.sort()) throw new IllegalArgumentException("position sort mismatch");
        String sql = SELECT + (query.scope().includeDescendants() ? " <@" : " =") + " CAST(:scope AS ltree)"
                + " AND status IN (:statuses) AND (:severity IS NULL OR severity = :severity)"
                + " AND (:assignee IS NULL OR assignee_user_id = :assignee)"
                + " AND (:component IS NULL OR component = :component)";
        var params = new MapSqlParameterSource().addValue("scope", query.scope().path().toString())
                .addValue("statuses", query.statuses().stream().map(Enum::name).toList())
                .addValue("severity", query.severity() == null ? null : query.severity().name(), Types.VARCHAR)
                .addValue("assignee", query.assignee(), Types.VARCHAR)
                .addValue("component", query.component(), Types.VARCHAR).addValue("limit", limit);
        if (after != null) {
            sql += afterPredicate(query.sort(), after.value() == null);
            params.addValue("afterId", after.caseId());
            if (after.value() != null) params.addValue("afterValue", Timestamp.from(after.value()));
        }
        sql += switch (query.sort()) {
            case LAST_SEEN_DESC -> " ORDER BY last_seen_at DESC, id";
            case DUE_AT -> " ORDER BY due_at ASC NULLS LAST, id";
            case CASE_ID -> " ORDER BY id";
        };
        String statement = sql + " LIMIT :limit";
        return ReportQueryTimeout.run(() -> jdbc.query(statement, params, PostgresErrorCaseRepositoryAdapter.ROW_MAPPER));
    }

    private static String afterPredicate(ActionListSort sort, boolean nullValue) {
        return switch (sort) {
            case LAST_SEEN_DESC -> " AND (last_seen_at < :afterValue OR (last_seen_at = :afterValue AND id > :afterId))";
            case CASE_ID -> " AND id > :afterId";
            case DUE_AT -> nullValue ? " AND due_at IS NULL AND id > :afterId"
                    : " AND (due_at > :afterValue OR (due_at = :afterValue AND id > :afterId) OR due_at IS NULL)";
        };
    }
}
