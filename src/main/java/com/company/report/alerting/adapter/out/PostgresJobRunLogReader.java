package com.company.report.alerting.adapter.out;

import com.company.report.alerting.application.port.JobRunLogReader;
import com.company.report.alerting.domain.JobRunSummary;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;

import java.sql.Timestamp;
import java.time.LocalDate;
import java.util.Objects;

/** {@link JobRunLogReader} on ops.job_run_log, served by idx_job_run_log_lookup (job_name, target_date, status). */
public class PostgresJobRunLogReader implements JobRunLogReader {

    private static final String SQL = """
            SELECT (SELECT max(target_date) FROM ops.job_run_log WHERE job_name = :job AND status = 'SUCCESS'),
                   (SELECT max(finished_at) FROM ops.job_run_log WHERE job_name = :job AND status = 'SUCCESS'),
                   (SELECT max(target_date) FROM ops.job_run_log WHERE job_name = :job),
                   -- failures since the latest success, whatever their target day (a retry of D-1 counts)
                   (SELECT count(*) FROM ops.job_run_log f
                    WHERE f.job_name = :job AND f.status = 'FAILED'
                      AND f.started_at > COALESCE((SELECT max(s.started_at) FROM ops.job_run_log s
                                                   WHERE s.job_name = :job AND s.status = 'SUCCESS'),
                                                  CAST('-infinity' AS timestamptz)))
            """;

    private final NamedParameterJdbcTemplate jdbc;

    public PostgresJobRunLogReader(JdbcTemplate jdbc) {
        this.jdbc = new NamedParameterJdbcTemplate(Objects.requireNonNull(jdbc, "jdbc must not be null"));
    }

    @Override
    public JobRunSummary summary(String jobName) {
        return jdbc.queryForObject(SQL, new MapSqlParameterSource("job", jobName), (rs, i) -> {
            Timestamp finished = rs.getTimestamp(2);
            return new JobRunSummary(jobName, rs.getObject(1, LocalDate.class),
                    finished == null ? null : finished.toInstant(), rs.getObject(3, LocalDate.class), rs.getInt(4));
        });
    }
}
