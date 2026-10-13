package com.company.report.errorcase.application.port;

import com.company.report.errorcase.domain.ActionListExport;
import com.company.report.errorcase.domain.ActionListFilters;
import com.company.report.shared.ScopePath;

public interface ActionListExportPort {
    ActionListExport read(long caller, ScopePath requestedScope, ActionListFilters filters);
}
