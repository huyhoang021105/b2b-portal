package com.company.report.bootstrap;

import com.company.report.telemetry.adapter.out.TelemetryViewRefresher;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.*;
import org.springframework.jdbc.core.JdbcTemplate;

@Configuration
@ConditionalOnProperty(name="reports.telemetry.refresh-once",havingValue="true")
public class TelemetryViewRefreshConfiguration {
    @Bean ApplicationRunner refreshTelemetryView(JdbcTemplate jdbc) {
        return args->new TelemetryViewRefresher(jdbc).refresh();
    }
}
