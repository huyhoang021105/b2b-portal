package com.company.report.alerting.domain;

import java.time.Duration;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.Objects;

/**
 * When the data of day D-1 is due. The pipeline is scheduled at {@code scheduledAt} on day D (local time).
 *
 * @param startGrace after scheduledAt + startGrace a run for D-1 must exist, otherwise "the job did not run"
 * @param sla        after scheduledAt + sla the data of D-1 must be built, otherwise "the data is late"
 */
public record FreshnessPolicy(ZoneId zone, LocalTime scheduledAt, Duration startGrace, Duration sla) {

    public FreshnessPolicy {
        Objects.requireNonNull(zone, "zone must not be null");
        Objects.requireNonNull(scheduledAt, "scheduledAt must not be null");
        Objects.requireNonNull(startGrace, "startGrace must not be null");
        Objects.requireNonNull(sla, "sla must not be null");
        if (startGrace.isNegative() || sla.isNegative() || startGrace.compareTo(sla) > 0) {
            throw new IllegalArgumentException("need 0 <= startGrace <= sla, was " + startGrace + " / " + sla);
        }
    }
}
