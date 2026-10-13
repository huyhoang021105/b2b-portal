package com.company.report.shared.adapter.out;

import com.company.report.shared.application.DatasetVersion;
import com.company.report.shared.application.port.DatasetVersionReader;
import org.springframework.jdbc.core.JdbcTemplate;

import java.sql.Timestamp;
import java.time.LocalDate;
import java.util.Objects;

/** {@link DatasetVersionReader} on ops.job_run_log, served by idx_job_run_log_lookup (job_name, target_date, ...). */
public class PostgresDatasetVersionReader implements DatasetVersionReader {

    private static final String VERSION_SQL = """
            SELECT count(*), count(*) FILTER (WHERE status <> 'RUNNING'), max(coalesce(finished_at, started_at))
            FROM ops.job_run_log
            WHERE job_name = ? AND target_date BETWEEN ? AND ?
            """;

    private final JdbcTemplate jdbc;

    public PostgresDatasetVersionReader(JdbcTemplate jdbc) {
        this.jdbc = Objects.requireNonNull(jdbc, "jdbc must not be null");
    }

    @Override
    public DatasetVersion current(String jobName, LocalDate from, LocalDate to) {
        return jdbc.queryForObject(VERSION_SQL, (rs, i) -> {
            Timestamp last = rs.getTimestamp(3);
            return new DatasetVersion(rs.getLong(1), rs.getLong(2), last == null ? null : last.toInstant());
        }, jobName, from, to);
    }
}
