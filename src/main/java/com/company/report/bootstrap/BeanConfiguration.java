package com.company.report.bootstrap;

import com.company.report.errorcase.adapter.out.InMemoryErrorCaseRepositoryAdapter;
import com.company.report.errorcase.adapter.out.PostgresErrorCaseRepositoryAdapter;
import com.company.report.errorcase.adapter.out.InMemoryRequestHourlyRollupRepositoryAdapter;
import com.company.report.errorcase.adapter.out.PostgresRequestHourlyRollupRepositoryAdapter;
import com.company.report.errorcase.application.port.ErrorCaseRepositoryPort;
import com.company.report.errorcase.application.port.RequestHourlyRollupRepositoryPort;
import com.company.report.errorcase.application.usecase.ErrorCaseService;
import com.company.report.errorcase.application.usecase.RequestHourlyRollupService;
import com.company.report.access.domain.ScopeFilter;
import com.company.report.fleet.adapter.out.CachingFleetDailyRollupQueryAdapter;
import com.company.report.fleet.adapter.out.FleetTrendViewRefresher;
import com.company.report.fleet.adapter.out.MaterializedFleetTrendQueryAdapter;
import com.company.report.fleet.adapter.out.PostgresFleetDailyRollupQueryAdapter;
import com.company.report.fleet.domain.FleetDailyRollup;
import com.company.report.shared.ScopePath;
import com.company.report.fleet.application.port.FleetDailyRollupQueryPort;
import com.company.report.fleet.application.usecase.FleetOverviewService;
import com.company.report.ingest.adapter.out.InMemoryIngestEventRepositoryAdapter;
import com.company.report.ingest.adapter.out.PostgresIngestEventRepositoryAdapter;
import com.company.report.ingest.adapter.out.ErrorCaseEventConsumer;
import com.company.report.errorcase.application.usecase.ErrorCaseCommandService;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.beans.factory.annotation.Value;
import com.company.report.ingest.application.port.IngestEventRepositoryPort;
import com.company.report.ingest.application.usecase.IngestEventService;
import com.company.report.shared.adapter.out.AsyncDatasetChangeDispatcher;
import com.company.report.shared.adapter.out.DatasetChangeNotifyingRecorder;
import com.company.report.shared.adapter.out.InMemoryJobRunRecorder;
import com.company.report.shared.adapter.out.PostgresJobRunRecorder;
import com.company.report.shared.application.JobNames;
import com.company.report.shared.application.port.DatasetChangeListener;
import com.company.report.shared.application.port.DatasetVersionReader;
import com.company.report.shared.application.port.ReportCache;
import com.company.report.shared.application.port.JobRunRecorder;
import com.company.report.telemetry.adapter.out.InMemoryTelemetryRepositoryAdapter;
import com.company.report.telemetry.adapter.out.InMemoryTelemetrySnapshotRepositoryAdapter;
import com.company.report.telemetry.adapter.out.PostgresTelemetryRollupRepositoryAdapter;
import com.company.report.telemetry.adapter.out.PostgresTelemetrySnapshotRepositoryAdapter;
import com.company.report.telemetry.application.port.BuildTelemetryDailyRollupUseCase;
import com.company.report.telemetry.application.port.BuildTelemetryDailySnapshotUseCase;
import com.company.report.telemetry.application.port.TelemetryRepositoryPort;
import com.company.report.telemetry.application.port.TelemetrySnapshotRepositoryPort;
import com.company.report.telemetry.application.usecase.BuildTelemetryDailyRollupService;
import com.company.report.telemetry.application.usecase.BuildTelemetryDailySnapshotService;
import com.company.report.telemetry.application.usecase.TelemetryService;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.JdbcTemplate;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.Executors;

/**
 * Spring @Configuration class responsible for wiring domain/application ports with infrastructure adapters.
 * In Clean / Hexagonal Architecture, core domain logic is decoupled from frameworks,
 * and dependency injection is configured here at the bootstrap boundary.
 */
@Configuration
public class BeanConfiguration {

    // --- Error Case Context (J2) ---
    @Bean
    public ErrorCaseRepositoryPort errorCaseRepositoryPort(Optional<JdbcTemplate> jdbcTemplate) {
        return jdbcTemplate
                .<ErrorCaseRepositoryPort>map(PostgresErrorCaseRepositoryAdapter::new)
                .orElseGet(InMemoryErrorCaseRepositoryAdapter::new);
    }

    @Bean
    public ErrorCaseService errorCaseService(ErrorCaseRepositoryPort errorCaseRepositoryPort) {
        return new ErrorCaseService(errorCaseRepositoryPort);
    }

    // --- Shared Job Foundation ---
    // Every DatasetChangeListener bean (report cache, fleet-trend view) hears about each committed rollup, on
    // its own thread; the context waits for pending calls on shutdown (one-shot jobs run).
    @Bean(destroyMethod = "close")
    public AsyncDatasetChangeDispatcher datasetChangeDispatcher(List<DatasetChangeListener> listeners) {
        return new AsyncDatasetChangeDispatcher(listeners, Executors.newSingleThreadExecutor(runnable -> {
            Thread thread = new Thread(runnable, "dataset-change");
            thread.setDaemon(true);
            return thread;
        }));
    }

    @Bean
    public JobRunRecorder jobRunRecorder(Optional<JdbcTemplate> jdbcTemplate, AsyncDatasetChangeDispatcher dispatcher) {
        JobRunRecorder recorder = jdbcTemplate
                .<JobRunRecorder>map(PostgresJobRunRecorder::new)
                .orElseGet(InMemoryJobRunRecorder::new);
        return new DatasetChangeNotifyingRecorder(recorder, dispatcher::datasetChanged,
                Set.of(JobNames.FLEET_DAILY_ROLLUP,JobNames.FLEET_VEHICLE_SNAPSHOT,BuildTelemetryDailySnapshotService.JOB_NAME));
    }

    // --- Telemetry Context (J2) ---
    @Bean
    public TelemetrySnapshotRepositoryPort telemetrySnapshotRepositoryPort(Optional<JdbcTemplate> jdbcTemplate) {
        return jdbcTemplate
                .<TelemetrySnapshotRepositoryPort>map(PostgresTelemetrySnapshotRepositoryAdapter::new)
                .orElseGet(InMemoryTelemetrySnapshotRepositoryAdapter::new);
    }

    @Bean
    public BuildTelemetryDailySnapshotService buildTelemetryDailySnapshotService(
            TelemetrySnapshotRepositoryPort snapshotPort,
            JobRunRecorder jobRunRecorder) {
        return new BuildTelemetryDailySnapshotService(snapshotPort, jobRunRecorder);
    }

    @Bean
    public TelemetryRepositoryPort telemetryRepositoryPort(Optional<JdbcTemplate> jdbcTemplate) {
        return jdbcTemplate
                .<TelemetryRepositoryPort>map(PostgresTelemetryRollupRepositoryAdapter::new)
                .orElseGet(InMemoryTelemetryRepositoryAdapter::new);
    }

    @Bean
    public BuildTelemetryDailyRollupService buildTelemetryDailyRollupService(
            TelemetryRepositoryPort telemetryRepositoryPort,
            JobRunRecorder jobRunRecorder) {
        return new BuildTelemetryDailyRollupService(telemetryRepositoryPort, jobRunRecorder);
    }

    @Bean
    public TelemetryService telemetryService(TelemetryRepositoryPort telemetryRepositoryPort) {
        return new TelemetryService(telemetryRepositoryPort);
    }

    // --- Ingest Context (J2 Track Bản Tin) ---
    @Bean
    public IngestEventRepositoryPort ingestEventRepositoryPort(Optional<JdbcTemplate> jdbcTemplate,
            ErrorCaseCommandService commands, ObjectMapper json, @Value("${error-cases.outbox-retry-limit:3}") int retryLimit) {
        return jdbcTemplate
                .<IngestEventRepositoryPort>map(jdbc -> new PostgresIngestEventRepositoryAdapter(jdbc,
                        new ErrorCaseEventConsumer(commands,json,jdbc,retryLimit)::accept))
                .orElseGet(InMemoryIngestEventRepositoryAdapter::new);
    }

    @Bean
    public IngestEventService ingestEventService(IngestEventRepositoryPort ingestEventRepositoryPort) {
        return new IngestEventService(ingestEventRepositoryPort);
    }

    // --- Request Hourly Rollup Context (J2) ---
    @Bean
    public RequestHourlyRollupRepositoryPort requestHourlyRollupRepositoryPort(Optional<JdbcTemplate> jdbcTemplate) {
        return jdbcTemplate
                .<RequestHourlyRollupRepositoryPort>map(PostgresRequestHourlyRollupRepositoryAdapter::new)
                .orElseGet(InMemoryRequestHourlyRollupRepositoryAdapter::new);
    }

    @Bean
    public RequestHourlyRollupService requestHourlyRollupService(
            RequestHourlyRollupRepositoryPort requestHourlyRollupRepositoryPort, JobRunRecorder recorder) {
        return new RequestHourlyRollupService(requestHourlyRollupRepositoryPort, recorder);
    }

    // --- Fleet Context (J1) ---
    // No DataSource (context smoke test): an empty report instead of failing to start.
    // fleet-overview and fleet-trend read through the report cache (none unless reports.cache.enabled);
    // fleet-trend from rpt.mv_fleet_trend while fresh when reports.fleet-trend.materialized-view.
    @Bean
    public FleetDailyRollupQueryPort fleetDailyRollupQueryPort(Optional<JdbcTemplate> jdbcTemplate, ReportCache cache,
            DatasetVersionReader versions, ObjectMapper json,
            @Value("${reports.fleet-trend.materialized-view:false}") boolean materializedView) {
        return jdbcTemplate
                .<FleetDailyRollupQueryPort>map(jdbc -> {
                    FleetDailyRollupQueryPort table = new PostgresFleetDailyRollupQueryAdapter(jdbc);
                    FleetDailyRollupQueryPort source = materializedView ? new MaterializedFleetTrendQueryAdapter(
                            table, jdbc, PostgresFleetDailyRollupQueryAdapter.DEFAULT_TIMEOUT_SECONDS) : table;
                    return new CachingFleetDailyRollupQueryAdapter(source, cache, versions, json);
                })
                .orElseGet(() -> new FleetDailyRollupQueryPort() {
                    @Override
                    public List<FleetDailyRollup> findByDate(LocalDate snapshotDate, ScopeFilter filter) {
                        return List.of();
                    }

                    @Override
                    public List<FleetDailyRollup> findTrend(ScopePath scope, LocalDate from, LocalDate to) {
                        return List.of();
                    }
                });
    }

    // Its own plain recorder: the announcing JobRunRecorder bean depends on this listener.
    @Bean
    @ConditionalOnProperty(name = "reports.fleet-trend.materialized-view", havingValue = "true")
    public DatasetChangeListener fleetTrendViewRefresher(Optional<JdbcTemplate> jdbcTemplate) {
        return jdbcTemplate
                .<DatasetChangeListener>map(jdbc -> new FleetTrendViewRefresher(jdbc, new PostgresJobRunRecorder(jdbc)))
                .orElseGet(() -> (job, day) -> { });
    }

    @Bean
    public FleetOverviewService fleetOverviewService(FleetDailyRollupQueryPort fleetDailyRollupQueryPort) {
        return new FleetOverviewService(fleetDailyRollupQueryPort);
    }
}
