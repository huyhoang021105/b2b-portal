package com.company.report.errorcase.application.port;

import com.company.report.errorcase.domain.*;
import java.util.List;

public interface ActionListQueryPort {
    List<ErrorCase> page(ActionListQuery query, ActionListPosition after, int limit);
}
