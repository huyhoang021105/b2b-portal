package com.company.report.shared.adapter.in;

import com.company.report.shared.application.PipelineBusyException;
import com.company.report.shared.application.port.ReportPipeline;
import org.slf4j.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import java.time.*;

public class ReportPipelineScheduler {
    private static final Logger log = LoggerFactory.getLogger(ReportPipelineScheduler.class);
    private final ReportPipeline pipeline;
    private final JdbcTemplate jdbc;
    private final Clock clock;
    private final Duration window;
    private LocalDate pending;
    private Instant deadline;
    public ReportPipelineScheduler(ReportPipeline pipeline, JdbcTemplate jdbc, Clock clock, Duration window) {
        if (window.isNegative() || window.isZero()) throw new IllegalArgumentException("scheduler retry window must be positive");
        this.pipeline = pipeline; this.jdbc = jdbc; this.clock = clock; this.window = window;
    }
    @Scheduled(cron = "${jobs.scheduler.cron:0 0 2 * * *}", zone = "${jobs.scheduler.zone:Asia/Ho_Chi_Minh}")
    public synchronized void trigger() {
        pending = LocalDate.now(clock).minusDays(1); deadline = clock.instant().plus(window); retry();
    }
    @Scheduled(fixedDelayString = "${jobs.scheduler.retry-delay:PT10S}", initialDelayString = "${jobs.scheduler.retry-delay:PT10S}")
    public synchronized void retry() {
        if (pending == null) return;
        if (clock.instant().isAfter(deadline)) { log.warn("report scheduler retry budget exhausted day={}",pending); pending = null; return; }
        Boolean completed = jdbc.queryForObject("SELECT EXISTS(SELECT 1 FROM ops.job_run_log WHERE job_name = 'report_write_pipeline' AND target_date = ? AND status = 'SUCCESS')", Boolean.class,pending);
        if (Boolean.TRUE.equals(completed)) { pending = null; return; }
        try { pipeline.run(pending,pending); pending = null; }
        catch (PipelineBusyException ex) { log.info("report scheduler skipped day={} reason=lock_busy",pending); }
        catch (RuntimeException ex) { log.warn("report scheduler failed day={}; retry remains pending",pending); }
    }
}
