package com.company.report.bootstrap;

import com.company.report.access.adapter.out.PostgresScopeGrantReader;
import com.company.report.access.application.port.ScopeGrantReader;
import com.company.report.access.application.usecase.ReportAccessService;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.JdbcTemplate;

import java.time.Clock;
import java.util.List;
import java.util.Optional;

/** Access context (J1): which scopes the callers of the J1 report endpoints may read. */
@Configuration
public class AccessConfiguration {

    // No DataSource (context smoke test): nobody has a grant, so every scope is refused (fail closed).
    @Bean
    public ScopeGrantReader scopeGrantReader(Optional<JdbcTemplate> jdbcTemplate) {
        return jdbcTemplate
                .<ScopeGrantReader>map(PostgresScopeGrantReader::new)
                .orElseGet(() -> (user, at) -> List.of());
    }

    @Bean
    public ReportAccessService reportAccessService(ScopeGrantReader grants) {
        return new ReportAccessService(grants, Clock.systemUTC());
    }
}
