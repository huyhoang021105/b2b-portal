package com.company.report.fleet.adapter.in;

import com.company.report.access.adapter.in.ReportCallerFilter;
import com.company.report.access.application.usecase.ReportAccessService;
import com.company.report.fleet.adapter.in.dto.FleetOverviewResponse;
import com.company.report.fleet.adapter.in.dto.FleetTrendRequest;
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

/**
 * Daily rollup of one scope over a range, oldest first. Only the requested scope's own row per day, never its
 * children; the caller must still be allowed to read that scope. meta describes the build of {@code to}.
 */
@RestController
@RequestMapping("/reports/fleet-trend")
public class FleetTrendController {

    private final FleetOverviewUseCase useCase;
    private final ReportAccessService access;
    private final ReportMetaService meta;

    public FleetTrendController(FleetOverviewUseCase useCase, ReportAccessService access, ReportMetaService meta) {
        this.useCase = useCase;
        this.access = access;
        this.meta = meta;
    }

    @GetMapping
    public ReportResponse<List<FleetOverviewResponse>> trend(@Valid FleetTrendRequest request, HttpServletRequest http) {
        ScopePath scope = ScopePath.parse(request.scopePath());
        access.filterFor(ReportCallerFilter.requireCaller(http), scope);   // 403 if not allowed
        List<FleetOverviewResponse> rows = useCase.trend(scope, request.from(), request.to()).stream()
                .map(FleetOverviewResponse::fromDomain)
                .toList();
        return ReportResponse.of(rows, meta.meta(JobNames.FLEET_DAILY_ROLLUP, request.to()));
    }
}
