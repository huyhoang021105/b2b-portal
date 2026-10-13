package com.company.report.bootstrap;

import com.company.report.access.adapter.in.ReportCallerFilter;
import com.company.report.access.adapter.out.PostgresPermissionGrantReader;
import com.company.report.access.adapter.out.PostgresScopeGrantReader;
import com.company.report.access.application.port.PermissionGrantReader;
import com.company.report.access.application.port.ScopeGrantReader;
import com.company.report.access.application.usecase.PermissionChecker;
import com.company.report.access.application.usecase.ReportAccessService;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.JdbcTemplate;

import java.time.Clock;
import java.util.List;
import java.util.Optional;

/** Access context (J1): who calls the J1 report endpoints and which scopes they may read. */
@Configuration
public class AccessConfiguration {

    // No DataSource (context smoke test): nobody has a grant, so every scope is refused (fail closed).
    @Bean
    public ScopeGrantReader scopeGrantReader(Optional<JdbcTemplate> jdbcTemplate) {
        return jdbcTemplate
                .<ScopeGrantReader>map(PostgresScopeGrantReader::new)
                .orElseGet(() -> (user, at) -> List.of());
    }

    // No DataSource: nobody holds a write permission (fail closed).
    @Bean
    public PermissionGrantReader permissionGrantReader(Optional<JdbcTemplate> jdbcTemplate) {
        return jdbcTemplate
                .<PermissionGrantReader>map(PostgresPermissionGrantReader::new)
                .orElseGet(() -> (user, code, country) -> List.of());
    }

    @Bean
    public PermissionChecker permissionChecker(PermissionGrantReader grants) {
        return new PermissionChecker(grants);
    }

    @Bean
    public ReportAccessService reportAccessService(ScopeGrantReader grants) {
        return new ReportAccessService(grants, Clock.systemUTC());
    }

    @Bean
    public FilterRegistrationBean<ReportCallerFilter> reportCallers(ObjectMapper json,
            @Value("${reports.api-tokens:}") String tokens) {
        FilterRegistrationBean<ReportCallerFilter> registration =
                new FilterRegistrationBean<>(new ReportCallerFilter(tokens, json));
        registration.setOrder(Integer.MIN_VALUE + 2);
        return registration;
    }
}
