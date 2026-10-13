package com.company.report.requestreport.adapter.in;

import com.company.report.access.adapter.in.ReportCallerFilter;
import com.company.report.access.application.usecase.ReportAccessService;
import com.company.report.requestreport.application.usecase.RequestReportService;
import com.company.report.requestreport.domain.RequestReportQuery;
import com.company.report.shared.ScopePath;
import com.company.report.shared.application.OperationsUnavailableException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import java.util.List;
import java.util.function.Supplier;

@RestController
public class RequestReportController {
    private final RequestReportService reports;
    private final ReportAccessService access;

    public RequestReportController(RequestReportService reports, ReportAccessService access) {
        this.reports = reports;
        this.access = access;
    }

    @GetMapping("/reports/requests/hourly")
    public ResponseEntity<RequestReportResponse<RequestReportResponse.Hourly>> hourly(
            @Valid RequestReportParams params, HttpServletRequest http) {
        return response(() -> reports.hourly(query(params, http)).stream().map(RequestReportResponse.Hourly::from).toList());
    }

    @GetMapping("/requests/top-errors")
    public ResponseEntity<RequestReportResponse<RequestReportResponse.Error>> topErrors(
            @Valid RequestReportParams params, @RequestParam(name="limit", defaultValue="20") int limit,
            HttpServletRequest http) {
        return response(() -> reports.topErrors(query(params, http), limit).stream().map(RequestReportResponse.Error::from).toList());
    }

    private RequestReportQuery query(RequestReportParams params, HttpServletRequest http) {
        var scope = access.filterFor(ReportCallerFilter.requireCaller(http), ScopePath.parse(params.scopePath()));
        return new RequestReportQuery(params.from(), params.to(), scope, params.component(), params.route());
    }

    private <T> ResponseEntity<RequestReportResponse<T>> response(Supplier<List<T>> read) {
        try {
            return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(RequestReportResponse.of(read.get()));
        } catch (DataAccessResourceFailureException ex) {
            throw new OperationsUnavailableException("request report database unavailable, retry later");
        }
    }
}
