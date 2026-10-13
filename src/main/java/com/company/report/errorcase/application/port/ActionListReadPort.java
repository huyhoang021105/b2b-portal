package com.company.report.errorcase.application.port;

import com.company.report.errorcase.application.ActionListReadResult;
import com.company.report.errorcase.domain.ActionListFilters;
import com.company.report.shared.ScopePath;

/** Resolve grants and read one list page in the same transaction snapshot. */
public interface ActionListReadPort {
    ActionListReadResult read(long caller, ScopePath scope, ActionListFilters filters, String cursor, int pageSize);
}
