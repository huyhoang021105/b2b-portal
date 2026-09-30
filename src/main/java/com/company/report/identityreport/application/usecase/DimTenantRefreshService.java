package com.company.report.identityreport.application.usecase;

import com.company.report.identityreport.application.port.DimTenantRefreshPort;
import com.company.report.shared.application.JobFailureMessage;
import com.company.report.shared.application.port.JobRunRecorder;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.time.LocalDate;
import java.util.Objects;
import java.util.UUID;

/**
 * Job {@value #JOB_NAME}: copies identity.tenant into rpt.dim_tenant and logs the run in
 * ops.job_run_log (decision 008). Safe to re-run: unchanged tenants are not rewritten.
 */
public class DimTenantRefreshService {

    public static final String JOB_NAME = "dim_tenant_refresh";

    private static final Logger log = LoggerFactory.getLogger(DimTenantRefreshService.class);

    private final DimTenantRefreshPort refreshPort;
    private final JobRunRecorder jobRunRecorder;

    public DimTenantRefreshService(DimTenantRefreshPort refreshPort, JobRunRecorder jobRunRecorder) {
        this.refreshPort = Objects.requireNonNull(refreshPort, "refreshPort must not be null");
        this.jobRunRecorder = Objects.requireNonNull(jobRunRecorder, "jobRunRecorder must not be null");
    }

    /**
     * @param runDate business date written to job_run_log.target_date; the dim itself has no date
     * @return number of dim rows inserted or changed
     */
    public int refresh(LocalDate runDate) {
        Objects.requireNonNull(runDate, "runDate must not be null");
        UUID runId = jobRunRecorder.start(JOB_NAME, runDate);
        int rows;
        try {
            rows = refreshPort.refreshFromSource();
        } catch (RuntimeException e) {
            String reason = JobFailureMessage.of(e);
            jobRunRecorder.fail(runId, reason);
            log.error("job failed job_name={} run_id={} target_date={} reason={}", JOB_NAME, runId, runDate, reason);
            throw e;
        }
        jobRunRecorder.succeed(runId, rows);
        log.info("job succeeded job_name={} run_id={} target_date={} rows={}", JOB_NAME, runId, runDate, rows);
        return rows;
    }
}
