package com.company.report.errorcase.application.usecase;

import com.company.report.errorcase.application.port.ActionListQueryPort;
import com.company.report.errorcase.domain.*;
import java.util.Objects;

public class ActionListService {
    public static final int MAX_PAGE_SIZE = 200;
    private final ActionListQueryPort queries;

    public ActionListService(ActionListQueryPort queries) { this.queries = Objects.requireNonNull(queries); }

    public ActionListPage page(ActionListQuery query, ActionListPosition after, int size) {
        if (size < 1 || size > MAX_PAGE_SIZE) throw new IllegalArgumentException("page size must be 1..200");
        var rows = queries.page(query, after, size + 1);
        boolean more = rows.size() > size;
        var items = more ? rows.subList(0, size) : rows;
        return new ActionListPage(items, more ? query.sort().position(items.get(items.size() - 1)) : null);
    }
}
