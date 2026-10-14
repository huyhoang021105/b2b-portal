package com.company.report.alerting.domain;

import java.time.Duration;

public enum J2AlertRule {
    R1_REQUEST_ERROR_RATE(new RulePolicy(2,2,Duration.ofHours(1),false)),
    R2_REQUEST_P95(new RulePolicy(2,2,Duration.ofHours(1),false)),
    C1_P1_CASE_OVERDUE(new RulePolicy(1,1,Duration.ZERO,false)),
    T1_TELEMETRY_MISSING(new RulePolicy(2,1,Duration.ofDays(1),false));
    private final RulePolicy policy;
    J2AlertRule(RulePolicy policy) { this.policy=policy; }
    public RulePolicy policy() { return policy; }
    public String runbook() { return "docs/runbooks/"+name()+".md"; }
}
