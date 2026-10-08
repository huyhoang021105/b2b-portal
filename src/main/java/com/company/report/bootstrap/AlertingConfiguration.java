package com.company.report.bootstrap;

import com.company.report.alerting.adapter.out.PostgresJobRunLogReader;
import com.company.report.alerting.application.port.JobRunLogReader;
import com.company.report.alerting.application.usecase.FreshnessService;
import com.company.report.alerting.domain.FreshnessPolicy;
import com.company.report.alerting.domain.JobRunSummary;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.JdbcTemplate;

import java.time.Clock;
import java.time.Duration;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Optional;

/** Alerting context (J1): freshness watchdog. */
@Configuration
public class AlertingConfiguration {

    // No DataSource (context smoke test): every job reads as never run instead of failing to start.
    @Bean
    public JobRunLogReader jobRunLogReader(Optional<JdbcTemplate> jdbcTemplate) {
        return jdbcTemplate
                .<JobRunLogReader>map(PostgresJobRunLogReader::new)
                .orElseGet(() -> job -> new JobRunSummary(job, null, null, null, 0));
    }

    @Bean
    public FreshnessService freshnessService(JobRunLogReader reader,
            @Value("${alerts.freshness.zone:Asia/Ho_Chi_Minh}") String zone,
            @Value("${alerts.freshness.scheduled-at:02:00}") String scheduledAt,
            @Value("${alerts.freshness.start-grace:PT30M}") String startGrace,
            @Value("${alerts.freshness.sla:PT2H}") String sla,
            @Value("${alerts.freshness.jobs}") List<String> jobs) {
        FreshnessPolicy policy = new FreshnessPolicy(ZoneId.of(zone), LocalTime.parse(scheduledAt),
                Duration.parse(startGrace), Duration.parse(sla));
        return new FreshnessService(reader, policy, jobs, Clock.systemUTC());
    }
}
