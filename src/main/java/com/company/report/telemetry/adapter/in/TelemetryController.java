package com.company.report.telemetry.adapter.in;

import com.company.report.telemetry.application.port.TelemetryQueryUseCase;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;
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
            @RequestParam(name = "date", required = false)
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date) {
        LocalDate queryDate = (date != null) ? date : LocalDate.now();
        var rollups = queryUseCase.listRollups(queryDate);
        var response = rollups.stream()
                .map(TelemetryResponse::fromDomain)
                .toList();
        return ResponseEntity.ok(response);
    }
}
