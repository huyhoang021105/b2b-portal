package com.company.report.bootstrap;

import com.company.report.alerting.adapter.out.*;
import com.company.report.alerting.application.usecase.J2AlertEvaluationService;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.*;
import org.springframework.core.env.Environment;
import org.springframework.jdbc.core.JdbcTemplate;
import java.time.*;

@Configuration
@ConditionalOnProperty(name="alerts.j2.replay.from")
public class J2AlertReplayConfiguration {
    @Bean ApplicationRunner replayJ2Alerts(JdbcTemplate jdbc,Environment env) {
        return args -> new J2AlertEvaluationService(new PostgresAlertStore(jdbc),new PostgresJ2AlertMetricsReader(jdbc))
            .evaluate(LocalDate.parse(env.getRequiredProperty("alerts.j2.replay.from")),
                    LocalDate.parse(env.getRequiredProperty("alerts.j2.replay.to")),
                    Instant.parse(env.getRequiredProperty("alerts.j2.replay.now")));
    }
}
