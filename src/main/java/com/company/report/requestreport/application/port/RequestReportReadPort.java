package com.company.report.requestreport.application.port;

import com.company.report.requestreport.application.RequestReadResult;
import com.company.report.requestreport.domain.*;
import com.company.report.shared.ScopePath;
import java.time.Instant;

public interface RequestReportReadPort {
    RequestReadResult<RequestHourlyMetric> hourly(long caller, ScopePath scope, Instant from, Instant to, String component, String route);
    RequestReadResult<RequestErrorMetric> topErrors(long caller, ScopePath scope, Instant from, Instant to, String component, String route, int limit);
}
