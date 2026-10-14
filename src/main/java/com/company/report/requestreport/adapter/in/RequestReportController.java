package com.company.report.requestreport.adapter.in;

import com.company.report.access.adapter.in.ReportCallerFilter;
import com.company.report.requestreport.application.port.RequestReportReadPort;
import com.company.report.requestreport.application.RequestReadResult;
import com.company.report.shared.ScopePath;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import java.util.function.Function;

@RestController
public class RequestReportController {
    private final RequestReportReadPort reports;
    public RequestReportController(RequestReportReadPort reports) { this.reports=reports; }

    @GetMapping("/reports/requests/hourly")
    public ResponseEntity<RequestReportResponse<RequestReportResponse.Hourly>> hourly(
            @Valid RequestReportParams params, HttpServletRequest http) {
        return response(reports.hourly(ReportCallerFilter.requireCaller(http),ScopePath.parse(params.scopePath()),
                params.from(),params.to(),params.component(),params.route()),RequestReportResponse.Hourly::from);
    }
    @GetMapping("/requests/top-errors")
    public ResponseEntity<RequestReportResponse<RequestReportResponse.Error>> topErrors(
            @Valid RequestReportParams params, @RequestParam(name="limit",defaultValue="20") int limit, HttpServletRequest http) {
        return response(reports.topErrors(ReportCallerFilter.requireCaller(http),ScopePath.parse(params.scopePath()),
                params.from(),params.to(),params.component(),params.route(),limit),RequestReportResponse.Error::from);
    }
    private <T,R> ResponseEntity<RequestReportResponse<R>> response(RequestReadResult<T> read,Function<T,R> map) {
        var meta=new RequestReportResponse.Meta(read.version().committedAt(),read.generatedAt(),
                read.version().revision()==0?null:read.version().revision(),null);
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .body(new RequestReportResponse<>(read.rows().stream().map(map).toList(),meta));
    }
}
