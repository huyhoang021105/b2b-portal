package com.company.report.alerting.adapter.in;

import com.company.report.alerting.application.usecase.FreshnessService;
import com.company.report.alerting.domain.JobFreshness;
import com.fasterxml.jackson.annotation.JsonProperty;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

/** Freshness watchdog (sổ tay tuần 6): job names and dates only, no tenant data, so no scope check. */
@RestController
public class FreshnessController {

    private final FreshnessService service;

    public FreshnessController(FreshnessService service) {
        this.service = service;
    }

    @GetMapping("/_meta/freshness")
    public Response freshness() {
        FreshnessService.Report report = service.check();
        return new Response(report.checkedAt(), report.policy().zone().getId(),
                report.policy().scheduledAt().toString(), report.policy().startGrace().toString(),
                report.policy().sla().toString(), report.jobs().stream().map(Job::from).toList());
    }

    public record Response(@JsonProperty("checked_at") Instant checkedAt,
                           @JsonProperty("zone") String zone,
                           @JsonProperty("scheduled_at") String scheduledAt,
                           @JsonProperty("start_grace") String startGrace,
                           @JsonProperty("sla") String sla,
                           @JsonProperty("jobs") List<Job> jobs) {
    }

    public record Job(@JsonProperty("job_name") String jobName,
                      @JsonProperty("status") JobFreshness.Status status,
                      @JsonProperty("expected_date") LocalDate expectedDate,
                      @JsonProperty("last_success_date") LocalDate lastSuccessDate,
                      @JsonProperty("last_success_finished_at") Instant lastSuccessFinishedAt,
                      @JsonProperty("data_age_hours") Long dataAgeHours,
                      @JsonProperty("consecutive_failures") int consecutiveFailures) {

        static Job from(JobFreshness f) {
            return new Job(f.jobName(), f.status(), f.expectedDate(), f.lastSuccessDate(), f.lastSuccessFinishedAt(),
                    f.dataAgeHours(), f.consecutiveFailures());
        }
    }
}
