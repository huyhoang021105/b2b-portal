package com.company.report.fleet.adapter.in;

import com.company.report.fleet.adapter.in.dto.FleetOverviewRequest;
import com.company.report.fleet.adapter.in.dto.FleetOverviewResponse;
import com.company.report.fleet.application.port.FleetOverviewUseCase;
import com.company.report.shared.ScopePath;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/reports/fleet-overview")
public class FleetOverviewController {

    private final FleetOverviewUseCase useCase;

    public FleetOverviewController(FleetOverviewUseCase useCase) {
        this.useCase = useCase;
    }

    // Invalid date/scope_path -> MethodArgumentNotValidException -> 422 in GlobalExceptionHandler.
    @GetMapping
    public List<FleetOverviewResponse> overview(@Valid FleetOverviewRequest request) {
        return useCase.overview(request.date(), ScopePath.parse(request.scopePath())).stream()
                .map(FleetOverviewResponse::fromDomain)
                .toList();
    }
}
