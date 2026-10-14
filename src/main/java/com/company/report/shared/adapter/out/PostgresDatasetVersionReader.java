package com.company.report.shared.adapter.out;

import com.company.report.shared.application.DatasetVersion;
import com.company.report.shared.application.port.DatasetVersionReader;
import org.springframework.jdbc.core.JdbcTemplate;

import java.sql.Timestamp;
import java.time.LocalDate;
import java.util.Objects;

/**
 * {@link DatasetVersionReader} on ops.job_run_log (idx_job_run_log_lookup) and ops.dataset_revision (primary key).
 */
public class PostgresDatasetVersionReader implements DatasetVersionReader {

    // One statement, one snapshot: lifecycle and committed revision are read together.
    private static final String VERSION_SQL = """
            SELECT l.runs, l.finished, l.last_change, r.revision, r.committed_at
            FROM (SELECT count(*) AS runs, count(*) FILTER (WHERE status <> 'RUNNING') AS finished,
                         max(coalesce(finished_at, started_at)) AS last_change
                  FROM ops.job_run_log
                  WHERE job_name = ? AND target_date BETWEEN ? AND ?) l
            CROSS JOIN (SELECT coalesce(sum(revision), 0) AS revision, max(committed_at) AS committed_at
                        FROM ops.dataset_revision
                        WHERE dataset = ? AND target_date BETWEEN ? AND ?) r
            """;

    private final JdbcTemplate jdbc;

    public PostgresDatasetVersionReader(JdbcTemplate jdbc) {
        this.jdbc = Objects.requireNonNull(jdbc, "jdbc must not be null");
    }

    @Override
    public DatasetVersion current(String jobName, LocalDate from, LocalDate to) {
        return jdbc.queryForObject(VERSION_SQL, (rs, i) -> {
            Timestamp last = rs.getTimestamp(3);
            Timestamp committed = rs.getTimestamp(5);
            return new DatasetVersion(rs.getLong(1), rs.getLong(2), last == null ? null : last.toInstant(),
                    rs.getLong(4), committed == null ? null : committed.toInstant());
        }, jobName, from, to, jobName, from, to);
    }
}
