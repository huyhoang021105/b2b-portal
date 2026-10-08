package com.company.report.fleet.adapter.in.dto;

import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.BindParam;

import java.time.LocalDate;
import java.time.temporal.ChronoUnit;

/** Query parameters of GET /reports/fleet-trend; any violation becomes a 422 envelope. */
public record FleetTrendRequest(
        @NotNull(message = "from is required (YYYY-MM-DD)")
        @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
        LocalDate from,

        @NotNull(message = "to is required (YYYY-MM-DD)")
        @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
        LocalDate to,

        @NotBlank(message = "scope_path is required")
        @Pattern(regexp = "^[a-z0-9_]{1,64}(\\.[a-z0-9_]{1,64}){0,7}$",
                message = "scope_path must be lowercase dot-separated labels, e.g. vn.xanh_ha_noi")
        @BindParam("scope_path")
        String scopePath
) {

    /** Longest range one request may read (sổ tay tuần 5: over 365 days is a 422). */
    public static final int MAX_DAYS = 365;

    @AssertTrue(message = "range must have from <= to and at most 365 days")
    public boolean isRangeValid() {
        return from == null || to == null || (!to.isBefore(from) && ChronoUnit.DAYS.between(from, to) < MAX_DAYS);
    }
}
