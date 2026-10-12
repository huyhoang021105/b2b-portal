package com.company.report.telemetry.adapter.in;

import com.company.report.telemetry.application.port.TelemetryQueryUseCase;
import com.company.report.shared.ScopePath;
import com.company.report.access.adapter.in.ReportCallerFilter;
import com.company.report.access.application.usecase.ReportAccessService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.bind.annotation.RequestParam;

import java.util.List;

@RestController
@RequestMapping("/reports/telemetry-overview")
public class TelemetryController {

    private final TelemetryQueryUseCase queryUseCase;
    private final ReportAccessService access;

    public TelemetryController(TelemetryQueryUseCase queryUseCase, ReportAccessService access) {
        this.queryUseCase = queryUseCase;
        this.access = access;
    }

    @GetMapping
    public ResponseEntity<List<TelemetryResponse>> getTelemetryOverview(
            @RequestParam("scope_path") String scopePath, @Valid TelemetryOverviewRequest request, HttpServletRequest http) {
        var filter = access.filterFor(ReportCallerFilter.requireCaller(http), ScopePath.parse(scopePath));
        var rollups = queryUseCase.listRollups(request.date(), filter);
        var response = rollups.stream()
                .map(TelemetryResponse::fromDomain)
                .toList();
        return ResponseEntity.ok(response);
    }
}
