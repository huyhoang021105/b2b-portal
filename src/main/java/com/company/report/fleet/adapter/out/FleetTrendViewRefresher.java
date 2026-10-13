package com.company.report.fleet.adapter.out;

import com.company.report.shared.application.JobExecution;
import com.company.report.shared.application.JobNames;
import com.company.report.shared.application.port.DatasetChangeListener;
import com.company.report.shared.application.port.JobRunRecorder;
import org.springframework.jdbc.core.JdbcTemplate;

import java.time.LocalDate;
import java.util.Objects;

/**
 * Refreshes rpt.mv_fleet_trend after each committed fleet_daily_rollup run, as job {@value #JOB_NAME} in
 * ops.job_run_log; its start time is what {@link MaterializedFleetTrendQueryAdapter} compares to decide
 * freshness. CONCURRENTLY: trend readers are not blocked during the refresh. Other jobs are ignored.
 * {@code recorder} must be a plain recorder, not the one that announces changes (it would call back here).
 */
public class FleetTrendViewRefresher implements DatasetChangeListener {

    public static final String JOB_NAME = "mv_fleet_trend_refresh";

    private final JdbcTemplate jdbc;
    private final JobRunRecorder recorder;

    public FleetTrendViewRefresher(JdbcTemplate jdbc, JobRunRecorder recorder) {
        this.jdbc = Objects.requireNonNull(jdbc, "jdbc must not be null");
        this.recorder = Objects.requireNonNull(recorder, "recorder must not be null");
    }

    @Override
    public void datasetChanged(String jobName, LocalDate day) {
        if (!JobNames.FLEET_DAILY_ROLLUP.equals(jobName)) {
            return;
        }
        JobExecution.run(recorder, JOB_NAME, day, runId -> {
            jdbc.execute("REFRESH MATERIALIZED VIEW CONCURRENTLY rpt.mv_fleet_trend");
            Integer rows = jdbc.queryForObject("SELECT count(*) FROM rpt.mv_fleet_trend", Integer.class);
            return rows == null ? 0 : rows;
        });
    }
}
