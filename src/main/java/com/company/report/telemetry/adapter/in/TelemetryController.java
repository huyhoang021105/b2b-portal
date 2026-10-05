package com.company.report.telemetry.adapter.in;

import com.company.report.telemetry.application.port.TelemetryQueryUseCase;
import com.company.report.shared.ScopePath;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/reports/telemetry-overview")
public class TelemetryController {

    private final TelemetryQueryUseCase queryUseCase;

    public TelemetryController(TelemetryQueryUseCase queryUseCase) {
        this.queryUseCase = queryUseCase;
    }

    @GetMapping
    public ResponseEntity<List<TelemetryResponse>> getTelemetryOverview(
            @Valid TelemetryOverviewRequest request) {
        var scope = ScopePath.parse(request.scopePath());
        var rollups = queryUseCase.listRollups(request.date());
        var response = rollups.stream()
                .filter(rollup -> rollup.getScopePath().startsWith(scope))
                .map(TelemetryResponse::fromDomain)
                .toList();
        return ResponseEntity.ok(response);
    }
}
