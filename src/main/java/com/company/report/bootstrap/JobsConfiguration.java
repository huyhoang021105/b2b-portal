package com.company.report.bootstrap;

import com.company.report.fleet.adapter.out.PostgresFleetDailyRollupWriterAdapter;
import com.company.report.fleet.adapter.out.PostgresVehicleSnapshotRepositoryAdapter;
import com.company.report.fleet.adapter.out.PostgresVehicleStateSourceAdapter;
import com.company.report.fleet.application.usecase.BuildFleetDailyRollupService;
import com.company.report.fleet.application.usecase.BuildVehicleDailySnapshotService;
import com.company.report.identityreport.adapter.out.PostgresDimTenantRefreshAdapter;
import com.company.report.identityreport.adapter.out.PostgresOrgDailySnapshotWriterAdapter;
import com.company.report.identityreport.adapter.out.PostgresUserDailySnapshotWriterAdapter;
import com.company.report.identityreport.application.usecase.BuildOrgDailySnapshotService;
import com.company.report.identityreport.application.usecase.BuildUserDailySnapshotService;
import com.company.report.identityreport.application.usecase.DimTenantRefreshService;
import com.company.report.shared.adapter.out.PostgresJobRunHistoryAdapter;
import com.company.report.shared.application.port.JobRunHistory;
import com.company.report.shared.application.port.JobRunRecorder;
import com.company.report.telemetry.application.port.BuildTelemetryDailyRollupUseCase;
import com.company.report.telemetry.application.port.BuildTelemetryDailySnapshotUseCase;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.JdbcTemplate;

import java.time.LocalDate;

/**
 * Job beans, active only in "run the jobs once" mode (decision 008 D5), e.g. the compose service
 * {@code jobs} with JOBS_RUN_FROM / JOBS_RUN_TO (env vars bind to jobs.run.from / jobs.run.to).
 * The API process never sets them, so it needs no job bean and no DataSource-free fallback.
 * The {@link JobRunRecorder} itself comes from {@link BeanConfiguration} (shared with the J2 jobs).
 */
@Configuration
@ConditionalOnProperty(prefix = "jobs.run", name = "from")
public class JobsConfiguration {

    @Bean
    public JobRunHistory jobRunHistory(JdbcTemplate jdbc) {
        return new PostgresJobRunHistoryAdapter(jdbc);
    }

    @Bean
    public DimTenantRefreshService dimTenantRefreshService(JdbcTemplate jdbc, JobRunRecorder recorder) {
        return new DimTenantRefreshService(new PostgresDimTenantRefreshAdapter(jdbc), recorder);
    }

    @Bean
    public BuildVehicleDailySnapshotService buildVehicleDailySnapshotService(
            JdbcTemplate jdbc, JobRunRecorder recorder, JobRunHistory history) {
        return new BuildVehicleDailySnapshotService(new PostgresVehicleStateSourceAdapter(jdbc),
                new PostgresVehicleSnapshotRepositoryAdapter(jdbc), recorder, history);
    }

    @Bean
    public BuildFleetDailyRollupService buildFleetDailyRollupService(
            JdbcTemplate jdbc, JobRunRecorder recorder, JobRunHistory history) {
        return new BuildFleetDailyRollupService(new PostgresFleetDailyRollupWriterAdapter(jdbc), recorder, history);
    }

    @Bean
    public BuildOrgDailySnapshotService buildOrgDailySnapshotService(
            JdbcTemplate jdbc, JobRunRecorder recorder, JobRunHistory history) {
        return new BuildOrgDailySnapshotService(new PostgresOrgDailySnapshotWriterAdapter(jdbc), recorder, history);
    }

    @Bean
    public BuildUserDailySnapshotService buildUserDailySnapshotService(JdbcTemplate jdbc, JobRunRecorder recorder) {
        return new BuildUserDailySnapshotService(new PostgresUserDailySnapshotWriterAdapter(jdbc), recorder);
    }

    // The two telemetry use cases are J2's beans from BeanConfiguration (decision 006 section 5.2).
    @Bean
    public DailyJobsRunner dailyJobsRunner(@Value("${jobs.run.from}") String from,
                                           @Value("${jobs.run.to:${jobs.run.from}}") String to,
                                           DimTenantRefreshService dimTenantRefresh,
                                           BuildVehicleDailySnapshotService vehicleSnapshot,
                                           BuildFleetDailyRollupService fleetRollup,
                                           BuildTelemetryDailySnapshotUseCase telemetrySnapshot,
                                           BuildTelemetryDailyRollupUseCase telemetryRollup,
                                           BuildOrgDailySnapshotService orgSnapshot,
                                           BuildUserDailySnapshotService userSnapshot) {
        return new DailyJobsRunner(LocalDate.parse(from), LocalDate.parse(to), new DailyJobsRunner.Jobs(
                dimTenantRefresh, vehicleSnapshot, fleetRollup, telemetrySnapshot, telemetryRollup,
                orgSnapshot, userSnapshot));
    }
}
