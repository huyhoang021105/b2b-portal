package com.company.report.errorcase.adapter.out;

import com.company.report.shared.adapter.out.PostgresDatasetRevisionWriter;
import com.company.report.errorcase.domain.ActionListDataset;
import com.company.report.errorcase.application.port.ErrorCaseRepositoryPort;
import com.company.report.errorcase.domain.ErrorCase;
import com.company.report.errorcase.domain.ErrorCaseStatus;
import com.company.report.errorcase.domain.ErrorSeverity;
import com.company.report.access.domain.ScopeFilter;
import com.company.report.shared.adapter.out.ReportQueryTimeout;
import org.springframework.dao.EmptyResultDataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.transaction.annotation.Transactional;

import java.sql.Timestamp;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

public class PostgresErrorCaseRepositoryAdapter implements ErrorCaseRepositoryPort {

    private static final String SELECT = """
            SELECT id, fingerprint, source, component, error_code, severity, status,
                   occurrence_count, first_seen_at, last_seen_at, tenant_path::text, assignee_user_id,
                   resolution_note, due_at, resolved_at, resolved_by
            FROM ops.error_case
            """;
    private static final String SQL_SELECT_ALL = SELECT + " ORDER BY last_seen_at DESC";

    private static final String SQL_SELECT_BY_COMPONENT = """
            SELECT id, fingerprint, source, component, error_code, severity, status,
                   occurrence_count, first_seen_at, last_seen_at, tenant_path::text, assignee_user_id,
                   resolution_note, due_at, resolved_at, resolved_by
            FROM ops.error_case
            WHERE component = ?
            ORDER BY last_seen_at DESC
            """;

    private static final String SQL_SELECT_BY_FINGERPRINT = """
            SELECT id, fingerprint, source, component, error_code, severity, status,
                   occurrence_count, first_seen_at, last_seen_at, tenant_path::text, assignee_user_id,
                   resolution_note, due_at, resolved_at, resolved_by
            FROM ops.error_case
            WHERE fingerprint = ? AND status NOT IN ('RESOLVED', 'WONT_FIX')
            LIMIT 1
            """;

    private static final String SQL_UPSERT = """
            INSERT INTO ops.error_case (
                id, fingerprint, source, component, error_category, error_code,
                title, severity, occurrence_count, first_seen_at, last_seen_at, status, updated_at
            ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, now())
            ON CONFLICT (id) DO UPDATE SET
                occurrence_count = EXCLUDED.occurrence_count,
                last_seen_at     = EXCLUDED.last_seen_at,
                status           = EXCLUDED.status,
                updated_at       = now()
            """;

    static final RowMapper<ErrorCase> ROW_MAPPER = (rs, rowNum) -> new ErrorCase(
            rs.getString("id"),
            rs.getString("fingerprint"),
            rs.getString("source"),
            rs.getString("component"),
            rs.getString("error_code"),
            ErrorSeverity.valueOf(rs.getString("severity")),
            ErrorCaseStatus.valueOf(rs.getString("status")),
            rs.getLong("occurrence_count"),
            rs.getTimestamp("first_seen_at").toInstant(),
            rs.getTimestamp("last_seen_at").toInstant(), rs.getString("tenant_path"),
            rs.getString("assignee_user_id"), rs.getString("resolution_note"),
            instant(rs.getTimestamp("due_at")), instant(rs.getTimestamp("resolved_at")), rs.getString("resolved_by")
    );

    private static java.time.Instant instant(Timestamp value) { return value == null ? null : value.toInstant(); }

    private final JdbcTemplate jdbcTemplate;

    public PostgresErrorCaseRepositoryAdapter(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = Objects.requireNonNull(jdbcTemplate, "jdbcTemplate must not be null");
    }

    @Override
    public List<ErrorCase> findScoped(ScopeFilter filter, String component) {
        String sql = SELECT
                + " WHERE tenant_path " + (filter.includeDescendants() ? "<@" : "=") + " CAST(:scope AS ltree)"
                + " AND (:component IS NULL OR component = :component) ORDER BY last_seen_at DESC, id";
        var params = new MapSqlParameterSource()
                .addValue("scope", filter.path().toString())
                .addValue("component", component == null || component.isBlank() ? null : component, java.sql.Types.VARCHAR);
        return ReportQueryTimeout.run(() -> ReportQueryTimeout.jdbc(jdbcTemplate, 5).query(sql, params, ROW_MAPPER));
    }

    @Override
    public List<ErrorCase> findAll() {
        return jdbcTemplate.query(SQL_SELECT_ALL, ROW_MAPPER);
    }

    @Override
    public List<ErrorCase> findByComponent(String component) {
        return jdbcTemplate.query(SQL_SELECT_BY_COMPONENT, ROW_MAPPER, component);
    }

    @Override
    public Optional<ErrorCase> findByFingerprint(String fingerprint) {
        try {
            ErrorCase result = jdbcTemplate.queryForObject(SQL_SELECT_BY_FINGERPRINT, ROW_MAPPER, fingerprint);
            return Optional.ofNullable(result);
        } catch (EmptyResultDataAccessException e) {
            return Optional.empty();
        }
    }

    @Override
    @Transactional
    public void save(ErrorCase errorCase) {
        String errorCategory = errorCase.getSource().toUpperCase();
        String title = errorCase.getErrorCode() + " in " + errorCase.getComponent();
        jdbcTemplate.update(
                SQL_UPSERT,
                errorCase.getId(),
                errorCase.getFingerprint(),
                errorCase.getSource(),
                errorCase.getComponent(),
                errorCategory,
                errorCase.getErrorCode(),
                title,
                errorCase.getSeverity().name(),
                (int) errorCase.getOccurrenceCount(),
                Timestamp.from(errorCase.getFirstSeenAt()),
                Timestamp.from(errorCase.getLastSeenAt()),
                errorCase.getStatus().name()
        );
        new PostgresDatasetRevisionWriter(jdbcTemplate)
                .bump(ActionListDataset.NAME,
                        ActionListDataset.PARTITION);
    }
}
