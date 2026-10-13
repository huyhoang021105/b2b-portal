package com.company.report.telemetry.adapter.in;

import com.company.report.access.adapter.in.ReportCallerFilter;
import com.company.report.shared.ScopePath;
import com.company.report.shared.adapter.in.dto.ReportParams;
import com.company.report.telemetry.application.port.TelemetryReportReadPort;
import com.company.report.telemetry.domain.TelemetryStatus;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.*;
import org.springframework.web.bind.annotation.*;
import java.time.LocalDate;
import java.util.List;

@RestController
@RequestMapping("/telemetry")
public class TelemetryReportController {
    private final TelemetryReportReadPort reader;
    public TelemetryReportController(TelemetryReportReadPort reader) { this.reader = reader; }

    @GetMapping("/daily")
    public ResponseEntity<TelemetryReportResponse<TelemetryReportResponse.Daily>> daily(
            @Valid DayRequest request, HttpServletRequest http) {
        var read = reader.daily(ReportCallerFilter.requireCaller(http), ScopePath.parse(request.scopePath()), request.date());
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .body(TelemetryReportResponse.of(TelemetryReportResponse.Daily.from(read.data()), read));
    }

    @GetMapping("/vehicles")
    public ResponseEntity<TelemetryReportResponse<List<TelemetryReportResponse.Vehicle>>> vehicles(
            @Valid VehiclesRequest request, HttpServletRequest http) {
        var read = reader.vehicles(ReportCallerFilter.requireCaller(http), ScopePath.parse(request.scopePath()), request.date(),
                request.dataStatus() == null ? null : TelemetryStatus.valueOf(request.dataStatus()), request.cursor(),
                request.pageSize() == null ? 50 : request.pageSize());
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(TelemetryReportResponse.of(
                read.data().stream().map(TelemetryReportResponse.Vehicle::from).toList(), read));
    }

    public record DayRequest(
            @NotNull @DateTimeFormat(iso=DateTimeFormat.ISO.DATE) LocalDate date,
            @NotBlank @Pattern(regexp=ReportParams.SCOPE_PATH_REGEX) @BindParam("scope_path") String scopePath) { }
    public record VehiclesRequest(
            @NotNull @DateTimeFormat(iso=DateTimeFormat.ISO.DATE) LocalDate date,
            @NotBlank @Pattern(regexp=ReportParams.SCOPE_PATH_REGEX) @BindParam("scope_path") String scopePath,
            @BindParam("data_status") String dataStatus,
            @Pattern(regexp="VEHICLE_ID") String sort,
            @Size(max=512) String cursor,
            @Min(1) @Max(200) @BindParam("page_size") Integer pageSize) { }
}
