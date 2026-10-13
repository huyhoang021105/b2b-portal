package com.company.report.errorcase.domain;

public enum ActionListSort {
    LAST_SEEN_DESC, DUE_AT, CASE_ID;

    public ActionListPosition position(ErrorCase row) {
        return new ActionListPosition(this, switch (this) {
            case LAST_SEEN_DESC -> row.getLastSeenAt();
            case DUE_AT -> row.getDueAt();
            case CASE_ID -> null;
        }, row.getId());
    }
}
