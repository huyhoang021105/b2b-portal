package com.company.report.identityreport.application.usecase;

import com.company.report.identityreport.application.port.DimTenantRefreshUseCase;
import com.company.report.identityreport.application.port.DimTenantRefreshPort;
import com.company.report.shared.application.JobExecution;
import com.company.report.shared.application.JobNames;
import com.company.report.shared.application.port.JobRunRecorder;

import java.time.LocalDate;
import java.util.Objects;

/**
 * Job {@value #JOB_NAME}: copies identity.tenant into rpt.dim_tenant and logs the run in
 * ops.job_run_log (decision 008). Safe to re-run: unchanged tenants are not rewritten.
 */
public class DimTenantRefreshService implements DimTenantRefreshUseCase {

    public static final String JOB_NAME = JobNames.DIM_TENANT_REFRESH;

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
    @Override
    public int refresh(LocalDate runDate) {
        Objects.requireNonNull(runDate, "runDate must not be null");
        return JobExecution.run(jobRunRecorder, JOB_NAME, runDate, runId -> refreshPort.refreshFromSource());
    }
}
