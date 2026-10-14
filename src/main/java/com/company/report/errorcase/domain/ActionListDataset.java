package com.company.report.errorcase.domain;

import java.time.LocalDate;

/** A single ledger partition for the current state of every case, independent of occurrence date. */
public final class ActionListDataset {
    public static final String NAME = "action_list";
    public static final LocalDate PARTITION = LocalDate.of(1970, 1, 1);
    private ActionListDataset() { }
}
