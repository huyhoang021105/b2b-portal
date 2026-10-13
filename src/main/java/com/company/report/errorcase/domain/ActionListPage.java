package com.company.report.errorcase.domain;

import java.util.List;

public record ActionListPage(List<ErrorCase> items, ActionListPosition next) {
    public ActionListPage { items = List.copyOf(items); }
}
