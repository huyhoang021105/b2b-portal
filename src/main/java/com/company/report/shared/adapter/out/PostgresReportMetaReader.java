package com.company.report.shared.adapter.out;

import com.company.report.shared.application.port.ReportMetaReader;
import org.springframework.jdbc.core.JdbcTemplate;

import java.time.LocalDate;
import java.util.Objects;
import java.util.Optional;

/** {@link ReportMetaReader} on ops.job_run_log, served by idx_job_run_log_lookup (job_name, target_date, status). */
public class PostgresReportMetaReader implements ReportMetaReader {

    private final JdbcTemplate jdbc;

    public PostgresReportMetaReader(JdbcTemplate jdbc) {
        this.jdbc = Objects.requireNonNull(jdbc, "jdbc must not be null");
    }

    @Override
    public Optional<Build> lastBuild(String jobName, LocalDate day) {
        return jdbc.query("""
                SELECT max(finished_at), count(*)
                FROM ops.job_run_log
                WHERE job_name = ? AND target_date = ? AND status = 'SUCCESS'
                HAVING count(*) > 0
                """, (rs, i) -> new Build(rs.getTimestamp(1).toInstant(), rs.getInt(2)), jobName, day)
                .stream().findFirst();
    }
}
