package com.company.report.fleet.adapter.in.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.BindParam;

import java.time.LocalDate;

/** Query parameters of GET /reports/fleet-overview; any violation becomes a 422 envelope. */
public record FleetOverviewRequest(
        @NotNull(message = "date is required (YYYY-MM-DD)")
        @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
        LocalDate date,

        // Same format as decision 006 section 1: lowercase ltree labels, 1-64 chars, max 8 levels.
        @NotBlank(message = "scope_path is required")
        @Pattern(regexp = "^[a-z0-9_]{1,64}(\\.[a-z0-9_]{1,64}){0,7}$",
                message = "scope_path must be lowercase dot-separated labels, e.g. vn.xanh_ha_noi")
        @BindParam("scope_path")
        String scopePath
) {
}
