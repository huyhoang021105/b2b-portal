package com.company.report.alerting.domain;

import java.time.Duration;

/**
 * The J1 alert rules. Each has its runbook in docs/runbooks/{id}.md (a test checks the file exists: an alert
 * without a runbook is not allowed). Policies are the values measured on incidents.yaml (docs/alerts/metrics.md).
 */
public enum AlertRule {

    /** The data of D-1 is not built by the freshness SLA, although the pipeline did start. */
    F1_DATA_LATE("Dữ liệu báo cáo trễ quá SLA", new RulePolicy(1, 1, Duration.ofHours(1), false)),
    /** The last two runs of a job failed. */
    F2_JOB_FAILING("Job lỗi 2 lần liên tiếp", new RulePolicy(1, 1, Duration.ofHours(1), false)),
    /** No run at all of the pipeline for D-1 after its scheduled time plus grace. */
    F3_JOB_NOT_RUN("Job đến giờ không chạy", new RulePolicy(1, 1, Duration.ofHours(1), true)),
    /** unassigned_over_7d jumps over its 7-day median, two days in a row. */
    D1_UNASSIGNED_SPIKE("Xe chưa gán driver quá 7 ngày tăng vọt", new RulePolicy(2, 2, Duration.ofDays(2), false)),
    /** Many vehicles removed in one day. */
    D2_REMOVED_SPIKE("Số xe bị xoá trong ngày bất thường", new RulePolicy(1, 1, Duration.ofDays(1), false)),
    /** fleet total_vehicles differs from telemetry vehicles_total for the same day and scope. */
    D3_FLEET_TELEMETRY_MISMATCH("Lệch tổng số xe J1–J2", new RulePolicy(1, 1, Duration.ZERO, false));

    private final String title;
    private final RulePolicy policy;

    AlertRule(String title, RulePolicy policy) {
        this.title = title;
        this.policy = policy;
    }

    public String title() {
        return title;
    }

    public RulePolicy policy() {
        return policy;
    }

    /** Path of the runbook from the repository root. */
    public String runbook() {
        return "docs/runbooks/" + name() + ".md";
    }
}
