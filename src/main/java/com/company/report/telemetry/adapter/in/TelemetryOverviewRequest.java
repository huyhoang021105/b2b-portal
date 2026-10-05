package com.company.report.telemetry.adapter.in;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.BindParam;

import java.time.LocalDate;

public record TelemetryOverviewRequest(
        @NotNull(message = "date is required (YYYY-MM-DD)")
        @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date,
        @NotBlank(message = "scope_path is required")
        @Pattern(regexp = "^[a-z0-9_]{1,64}(\\.[a-z0-9_]{1,64}){0,7}$",
                message = "scope_path must be a lowercase ltree path with at most 8 levels")
        @BindParam("scope_path") String scopePath
) {
}
