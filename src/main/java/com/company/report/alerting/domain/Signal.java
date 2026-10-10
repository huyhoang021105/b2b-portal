package com.company.report.alerting.domain;

/** What one evaluation of a rule saw for one scope. */
public enum Signal {
    /** The rule's condition holds. */
    BREACH,
    /** The condition was evaluated and does not hold. */
    OK,
    /** Too few samples to judge (min_sample): the evaluation neither fires nor recovers. */
    LOW_SAMPLE,
    /** No observation where one was expected; a breach only for absence rules. */
    ABSENT
}
