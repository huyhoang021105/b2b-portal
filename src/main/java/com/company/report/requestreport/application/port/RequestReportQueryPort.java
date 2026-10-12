package com.company.report.requestreport.application.port;

import com.company.report.requestreport.domain.*;
import java.util.List;

public interface RequestReportQueryPort {
    List<RequestHourlyMetric> hourly(RequestReportQuery query, int limit);
    List<RequestErrorMetric> topErrors(RequestReportQuery query, int limit);
}
