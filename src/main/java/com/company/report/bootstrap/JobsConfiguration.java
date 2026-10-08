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
import com.company.report.errorcase.application.usecase.RequestHourlyRollupService;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.scheduling.annotation.EnableScheduling;
import com.company.report.pipeline.application.DailyReportPipeline;
import com.company.report.shared.application.port.ReportPipeline;
import com.company.report.shared.adapter.out.ShedLockedReportPipeline;
import com.company.report.shared.adapter.in.ReportPipelineScheduler;
import net.javacrumbs.shedlock.core.LockProvider;
import net.javacrumbs.shedlock.provider.jdbctemplate.JdbcTemplateLockProvider;
import java.time.*;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.JdbcTemplate;

import java.time.LocalDate;

/** Job use cases are shared by scheduler, replay and the optional one-shot runner. */
@Configuration
@EnableScheduling
@ConditionalOnExpression("${jobs.scheduler.enabled:false} or ${jobs.replay.enabled:false} or '${jobs.run.from:}' != ''")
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

    @Bean
    public LockProvider reportLockProvider(JdbcTemplate jdbc) {
        return new com.company.report.shared.adapter.out.GuardedReportLockProvider(new JdbcTemplateLockProvider(JdbcTemplateLockProvider.Configuration.builder()
                .withJdbcTemplate(jdbc).withTableName("ops.shedlock").usingDbTime()
                .withLockedByValue(System.getenv().getOrDefault("HOSTNAME",java.util.UUID.randomUUID().toString())).build()),jdbc.getDataSource());
    }

    @Bean
    public ReportPipeline reportPipeline(LockProvider provider, JobRunRecorder recorder,
            DimTenantRefreshService dim, BuildVehicleDailySnapshotService vehicles, BuildFleetDailyRollupService fleet,
            BuildTelemetryDailySnapshotUseCase snapshots, BuildTelemetryDailyRollupUseCase telemetry,
            BuildOrgDailySnapshotService org, BuildUserDailySnapshotService users,
            RequestHourlyRollupService requests,
            @Value("${jobs.lock.maximum:PT10M}") String maximum, @Value("${jobs.lock.minimum:PT30S}") String minimum) {
        return new ShedLockedReportPipeline(provider,new DailyReportPipeline(dim,vehicles,fleet,snapshots,telemetry,org,users,
                requests,
                Duration.parse(maximum).dividedBy(2),System::nanoTime),
                recorder,Duration.parse(maximum),Duration.parse(minimum));
    }

    @Bean
    public com.company.report.shared.application.port.BackfillUseCase backfill(JdbcTemplate jdbc,JobRunRecorder recorder,
            LockProvider provider,DimTenantRefreshService dim,BuildVehicleDailySnapshotService vehicles,
            BuildFleetDailyRollupService fleet,BuildTelemetryDailySnapshotUseCase snapshots,
            BuildTelemetryDailyRollupUseCase telemetry,BuildOrgDailySnapshotService org,BuildUserDailySnapshotService users,
            RequestHourlyRollupService requests,
            @Value("${jobs.lock.maximum:PT10M}") String maximum,@Value("${jobs.lock.minimum:PT30S}") String minimum) {
        var tel=java.util.List.of(
            new com.company.report.shared.adapter.out.PostgresBackfillService.Work("telemetry_daily_snapshot",d -> snapshots.buildSnapshot(d,null)),
            new com.company.report.shared.adapter.out.PostgresBackfillService.Work("telemetry_daily_rollup",d -> telemetry.buildRollup(d,null)));
        var all=new java.util.ArrayList<com.company.report.shared.adapter.out.PostgresBackfillService.Work>();
        all.add(new com.company.report.shared.adapter.out.PostgresBackfillService.Work("dim_tenant_refresh",dim::refresh));
        all.add(new com.company.report.shared.adapter.out.PostgresBackfillService.Work("fleet_vehicle_snapshot",vehicles::build));
        all.add(new com.company.report.shared.adapter.out.PostgresBackfillService.Work("fleet_daily_rollup",fleet::build));
        all.addAll(tel);
        all.add(new com.company.report.shared.adapter.out.PostgresBackfillService.Work("org_daily_snapshot",org::build));
        all.add(new com.company.report.shared.adapter.out.PostgresBackfillService.Work("user_daily_snapshot",users::build));
        var requestJobs=java.util.List.of(new com.company.report.shared.adapter.out.PostgresBackfillService.Work(RequestHourlyRollupService.JOB_NAME,requests::buildDay));
        all.addAll(requestJobs);
        return new com.company.report.shared.adapter.out.PostgresBackfillService(jdbc,recorder,provider,
            Duration.parse(maximum),Duration.parse(minimum),java.util.Map.of("telemetry",tel,"pipeline",all,"requests",requestJobs));
    }

    @Bean
    @ConditionalOnProperty(name = "jobs.scheduler.enabled", havingValue = "true")
    public ReportPipelineScheduler reportScheduler(ReportPipeline pipeline, JdbcTemplate jdbc,
            @Value("${jobs.scheduler.zone:Asia/Ho_Chi_Minh}") String zone,
            @Value("${jobs.scheduler.retry-window:PT30M}") String window) {
        return new ReportPipelineScheduler(pipeline,jdbc,Clock.system(ZoneId.of(zone)),Duration.parse(window));
    }

    @Bean
    @ConditionalOnProperty(name = "jobs.scheduler.enabled", havingValue = "true")
    public com.company.report.shared.adapter.in.LateTelemetryRebuildScheduler lateTelemetryScheduler(
            JdbcTemplate jdbc,com.company.report.shared.application.port.BackfillUseCase backfill) {
        return new com.company.report.shared.adapter.in.LateTelemetryRebuildScheduler(jdbc,backfill);
    }

    @Bean
    @ConditionalOnProperty(prefix = "jobs.run", name = "from")
    public DailyJobsRunner dailyJobsRunner(@Value("${jobs.run.from}") String from,
                                           @Value("${jobs.run.to:${jobs.run.from}}") String to,
                                           ReportPipeline pipeline) {
        return new DailyJobsRunner(LocalDate.parse(from),LocalDate.parse(to),pipeline);
    }
}
