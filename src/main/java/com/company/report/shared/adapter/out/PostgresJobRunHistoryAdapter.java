package com.company.report.shared.adapter.out;

import com.company.report.shared.application.port.JobRunHistory;
import org.springframework.jdbc.core.JdbcTemplate;

import java.time.LocalDate;
import java.util.Objects;
import java.util.Optional;

/** {@link JobRunHistory} on {@code ops.job_run_log}, served by idx_job_run_log_lookup (job_name, target_date, status). */
public class PostgresJobRunHistoryAdapter implements JobRunHistory {

    private static final String SQL = """
            SELECT max(target_date)
            FROM ops.job_run_log
            WHERE job_name = ? AND status = 'SUCCESS' AND target_date < ?
            """;

    private final JdbcTemplate jdbc;

    public PostgresJobRunHistoryAdapter(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public Optional<LocalDate> lastSuccessBefore(String jobName, LocalDate date) {
        return Optional.ofNullable(jdbc.queryForObject(SQL, LocalDate.class,
                Objects.requireNonNull(jobName, "jobName"), Objects.requireNonNull(date, "date")));
    }
}
