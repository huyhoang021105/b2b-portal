package com.company.report.bootstrap;

import com.company.report.fleet.adapter.out.PostgresVehicleListQueryAdapter;
import com.company.report.fleet.application.port.VehicleListQueryPort;
import com.company.report.fleet.application.usecase.VehicleListService;
import com.company.report.identityreport.adapter.out.PostgresOrgOverviewQueryAdapter;
import com.company.report.identityreport.adapter.out.PostgresUserListQueryAdapter;
import com.company.report.identityreport.application.port.UserListQueryPort;
import com.company.report.identityreport.application.usecase.UserListService;
import com.company.report.identityreport.application.port.OrgOverviewQueryPort;
import com.company.report.identityreport.application.usecase.OrgOverviewService;
import com.company.report.shared.adapter.out.PostgresDatasetVersionReader;
import com.company.report.shared.adapter.out.PostgresReportMetaReader;
import com.company.report.shared.application.DatasetVersion;
import com.company.report.shared.application.ReportMetaService;
import com.company.report.shared.application.port.DatasetVersionReader;
import com.company.report.shared.application.port.ReportMetaReader;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.JdbcTemplate;

import java.time.Clock;
import java.util.List;
import java.util.Optional;

/** J1 report API: meta of every response, org-overview. */
@Configuration
public class ReportApiConfiguration {

    /** Report queries running longer are cancelled and answered with 503. */
    static final int QUERY_TIMEOUT_SECONDS = 5;

    // No DataSource (context smoke test): every day reads as never built.
    @Bean
    public ReportMetaService reportMetaService(Optional<JdbcTemplate> jdbcTemplate) {
        ReportMetaReader reader = jdbcTemplate
                .<ReportMetaReader>map(PostgresReportMetaReader::new)
                .orElseGet(() -> (job, day) -> Optional.empty());
        return new ReportMetaService(reader, Clock.systemUTC());
    }

    // No DataSource: nothing was ever built, so the version never moves.
    @Bean
    public DatasetVersionReader datasetVersionReader(Optional<JdbcTemplate> jdbcTemplate) {
        return jdbcTemplate
                .<DatasetVersionReader>map(PostgresDatasetVersionReader::new)
                .orElseGet(() -> (job, from, to) -> DatasetVersion.EMPTY);
    }

    @Bean
    public VehicleListService vehicleListService(Optional<JdbcTemplate> jdbcTemplate) {
        return new VehicleListService(jdbcTemplate
                .<VehicleListQueryPort>map(jdbc -> new PostgresVehicleListQueryAdapter(jdbc, QUERY_TIMEOUT_SECONDS))
                .orElseGet(() -> (day, filter, over, status, sort, after, limit) -> List.of()));
    }

    @Bean
    public UserListService userListService(Optional<JdbcTemplate> jdbcTemplate) {
        return new UserListService(jdbcTemplate
                .<UserListQueryPort>map(jdbc -> new PostgresUserListQueryAdapter(jdbc, QUERY_TIMEOUT_SECONDS))
                .orElseGet(() -> (day, filter, never, role, after, limit) -> List.of()));
    }

    @Bean
    public OrgOverviewService orgOverviewService(Optional<JdbcTemplate> jdbcTemplate) {
        return new OrgOverviewService(jdbcTemplate
                .<OrgOverviewQueryPort>map(jdbc -> new PostgresOrgOverviewQueryAdapter(jdbc, QUERY_TIMEOUT_SECONDS))
                .orElseGet(() -> (day, filter) -> List.of()));
    }
}
