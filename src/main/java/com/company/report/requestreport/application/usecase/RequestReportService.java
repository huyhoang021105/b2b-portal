package com.company.report.requestreport.application.usecase;

import com.company.report.requestreport.application.port.RequestReportQueryPort;
import com.company.report.requestreport.domain.*;
import java.util.List;
import java.util.Objects;

public class RequestReportService {
    public static final int MAX_HOURLY_ROWS = 1000;
    public static final int MAX_TOP_ERRORS = 100;
    private final RequestReportQueryPort query;

    public RequestReportService(RequestReportQueryPort query) {
        this.query = Objects.requireNonNull(query);
    }

    public List<RequestHourlyMetric> hourly(RequestReportQuery filter) {
        var rows = query.hourly(filter, MAX_HOURLY_ROWS + 1);
        if (rows.size() > MAX_HOURLY_ROWS)
            throw new IllegalArgumentException("hourly report exceeds 1000 rows; narrow the range or filters");
        return List.copyOf(rows);
    }

    public List<RequestErrorMetric> topErrors(RequestReportQuery filter, int limit) {
        if (limit < 1 || limit > MAX_TOP_ERRORS)
            throw new IllegalArgumentException("top errors limit must be between 1 and 100");
        return List.copyOf(query.topErrors(filter, limit));
    }
}
