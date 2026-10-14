package com.company.report.bootstrap;

import com.company.report.alerting.adapter.in.AlertScheduler;
import com.company.report.alerting.adapter.out.PostgresAlertStore;
import com.company.report.alerting.adapter.out.PostgresJobRunLogReader;
import com.company.report.alerting.adapter.out.PostgresRollupMetricsReader;
import com.company.report.alerting.application.port.JobRunLogReader;
import com.company.report.alerting.application.usecase.AlertEvaluationService;
import com.company.report.alerting.application.usecase.AlertService;
import com.company.report.alerting.application.usecase.FreshnessService;
import com.company.report.alerting.domain.FreshnessPolicy;
import com.company.report.alerting.domain.JobRunSummary;
import net.javacrumbs.shedlock.provider.jdbctemplate.JdbcTemplateLockProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.EnableScheduling;

import java.time.Clock;
import java.time.Duration;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Alerting context (J1): freshness watchdog, and the alert evaluation loop when enabled. */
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

    /** Off by default: the demo data is historical, so the freshness rules would fire on every tick. */
    @Configuration
    @EnableScheduling
    @ConditionalOnProperty(name = "alerts.evaluation.enabled", havingValue = "true")
    static class EvaluationConfiguration {

        @Bean
        public AlertEvaluationService alertEvaluationService(JdbcTemplate jdbc, FreshnessService freshness,
                @Value("${alerts.freshness.zone:Asia/Ho_Chi_Minh}") String zone,
                @Value("${alerts.evaluation.root-job:report_write_pipeline}") String rootJob) {
            return new AlertEvaluationService(new AlertService(new PostgresAlertStore(jdbc)),
                    new PostgresRollupMetricsReader(jdbc), freshness, ZoneId.of(zone), rootJob);
        }

        // The lock provider is built here, not exposed as a bean: JobsConfiguration injects its own by type.
        @Bean
        public com.company.report.alerting.application.usecase.J2AlertEvaluationService j2AlertEvaluationService(JdbcTemplate jdbc) {
            return new com.company.report.alerting.application.usecase.J2AlertEvaluationService(new PostgresAlertStore(jdbc),
                    new com.company.report.alerting.adapter.out.PostgresJ2AlertMetricsReader(jdbc));
        }

        @Bean
        public AlertScheduler alertScheduler(AlertEvaluationService evaluation, JdbcTemplate jdbc,
                com.company.report.alerting.application.usecase.J2AlertEvaluationService j2,
                @Value("${alerts.freshness.zone:Asia/Ho_Chi_Minh}") String zone,
                @Value("${alerts.evaluation.lookback-days:7}") int lookbackDays,
                @Value("${alerts.evaluation.lock-at-most:PT10M}") String lockAtMost) {
            JdbcTemplateLockProvider locks = new JdbcTemplateLockProvider(JdbcTemplateLockProvider.Configuration
                    .builder().withJdbcTemplate(jdbc).withTableName("ops.shedlock").usingDbTime()
                    .withLockedByValue(System.getenv().getOrDefault("HOSTNAME", UUID.randomUUID().toString()))
                    .build());
            return new AlertScheduler(evaluation, locks, Clock.system(ZoneId.of(zone)), lookbackDays,
                    Duration.parse(lockAtMost), () -> {
                        var clock=Clock.system(ZoneId.of(zone));
                        var today=java.time.LocalDate.now(clock);
                        j2.evaluate(today.minusDays(lookbackDays-1L),today,clock.instant());
                    });
        }
    }
}
