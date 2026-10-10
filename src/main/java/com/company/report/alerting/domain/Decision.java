package com.company.report.alerting.domain;

import java.util.Objects;

/** Result of one evaluation step: what to do with the alert, and the state to keep. */
public record Decision(Action action, AlertState next) {

    public enum Action {
        /** Open a new alert. */
        FIRE,
        /** An alert is open and stays open. */
        STILL_OPEN,
        /** Close the open alert. */
        RESOLVE,
        /** No alert open and none to open. */
        NONE,
        /** The observation is not newer than the last one applied: re-evaluation changes nothing. */
        ALREADY_SEEN
    }

    public Decision {
        Objects.requireNonNull(action, "action must not be null");
        Objects.requireNonNull(next, "next must not be null");
    }
}
