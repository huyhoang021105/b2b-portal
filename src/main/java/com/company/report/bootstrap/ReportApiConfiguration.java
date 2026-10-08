package com.company.report.bootstrap;

import com.company.report.shared.adapter.out.PostgresReportMetaReader;
import com.company.report.shared.application.ReportMetaService;
import com.company.report.shared.application.port.ReportMetaReader;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.JdbcTemplate;

import java.time.Clock;
import java.util.Optional;

/** Shared pieces of the J1 report API (meta of every response). */
@Configuration
public class ReportApiConfiguration {

    // No DataSource (context smoke test): every day reads as never built.
    @Bean
    public ReportMetaService reportMetaService(Optional<JdbcTemplate> jdbcTemplate) {
        ReportMetaReader reader = jdbcTemplate
                .<ReportMetaReader>map(PostgresReportMetaReader::new)
                .orElseGet(() -> (job, day) -> Optional.empty());
        return new ReportMetaService(reader, Clock.systemUTC());
    }
}
