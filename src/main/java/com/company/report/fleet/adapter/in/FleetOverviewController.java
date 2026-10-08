package com.company.report.fleet.adapter.in;

import com.company.report.access.adapter.in.ReportCallerFilter;
import com.company.report.access.application.usecase.ReportAccessService;
import com.company.report.access.domain.ScopeFilter;
import com.company.report.fleet.adapter.in.dto.FleetOverviewRequest;
import com.company.report.fleet.adapter.in.dto.FleetOverviewResponse;
import com.company.report.fleet.application.port.FleetOverviewUseCase;
import com.company.report.shared.ScopePath;
import com.company.report.shared.adapter.in.dto.ReportResponse;
import com.company.report.shared.application.JobNames;
import com.company.report.shared.application.ReportMetaService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/reports/fleet-overview")
public class FleetOverviewController {

    private final FleetOverviewUseCase useCase;
    private final ReportAccessService access;
    private final ReportMetaService meta;

    public FleetOverviewController(FleetOverviewUseCase useCase, ReportAccessService access, ReportMetaService meta) {
        this.useCase = useCase;
        this.access = access;
        this.meta = meta;
    }

    // Invalid date/scope_path -> 422; scope outside the caller's grants -> 403 (AccessExceptionHandler).
    @GetMapping
    public ReportResponse<List<FleetOverviewResponse>> overview(@Valid FleetOverviewRequest request,
                                                                HttpServletRequest http) {
        ScopeFilter filter = access.filterFor(ReportCallerFilter.requireCaller(http),
                ScopePath.parse(request.scopePath()));
        List<FleetOverviewResponse> rows = useCase.overview(request.date(), filter).stream()
                .map(FleetOverviewResponse::fromDomain)
                .toList();
        return ReportResponse.of(rows, meta.meta(JobNames.FLEET_DAILY_ROLLUP, request.date()));
    }
}
