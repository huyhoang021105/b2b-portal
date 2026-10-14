package com.company.report.alerting.domain;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Objects;

/**
 * One judged input of a rule for a scope, kept so the history can be replayed when an earlier day is corrected.
 *
 * @param at     time of the observation (end of the data day, or check time), kept to the microsecond as stored
 * @param signal what the condition said
 * @param detail short value shown with the alert, no personal data; may be null
 */
public record Observation(Instant at, Signal signal, String detail) {

    public Observation {
        at = Objects.requireNonNull(at, "at must not be null").truncatedTo(ChronoUnit.MICROS);
        Objects.requireNonNull(signal, "signal must not be null");
    }
}
