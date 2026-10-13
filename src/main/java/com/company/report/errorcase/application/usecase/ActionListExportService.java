package com.company.report.errorcase.application.usecase;

import com.company.report.errorcase.application.port.ActionListExportPort;
import com.company.report.errorcase.domain.ActionListExport;
import com.company.report.errorcase.domain.ActionListFilters;
import com.company.report.shared.ScopePath;
import java.util.Objects;

public class ActionListExportService {
    private final ActionListExportPort exports;

    public ActionListExportService(ActionListExportPort exports) { this.exports = Objects.requireNonNull(exports); }

    public ActionListExport export(long caller, ScopePath requestedScope, ActionListFilters filters) {
        return exports.read(caller, Objects.requireNonNull(requestedScope), Objects.requireNonNull(filters));
    }
}
