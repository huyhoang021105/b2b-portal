package com.company.report.fleet.domain;

import java.util.Arrays;
import java.util.stream.Collectors;

/**
 * The only orders GET /reports/vehicles accepts (sort whitelist). Each maps to a fixed SQL statement; the
 * request text is never put into SQL. Every order ends with vehicle_id so a page boundary is unique.
 */
public enum VehicleSort {
    VEHICLE_ID("vehicle_id"),
    UNASSIGNED_DAYS("unassigned_days"),
    UNASSIGNED_DAYS_DESC("-unassigned_days");

    private final String param;

    VehicleSort(String param) {
        this.param = param;
    }

    public String param() {
        return param;
    }

    /** Missing or blank: VEHICLE_ID. Anything not on the list: IllegalArgumentException (422). */
    public static VehicleSort parse(String value) {
        if (value == null || value.isBlank()) {
            return VEHICLE_ID;
        }
        return Arrays.stream(values()).filter(s -> s.param.equals(value)).findFirst()
                .orElseThrow(() -> new IllegalArgumentException("sort must be one of " + Arrays.stream(values())
                        .map(VehicleSort::param).collect(Collectors.joining(", "))));
    }
}
