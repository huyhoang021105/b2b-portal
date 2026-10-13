package com.company.report.dataexport.domain;

import java.util.Arrays;

/** The rpt tables the Data team gets as Parquet, one file per day and scope (columns: data-dictionary-j1 §10). */
public enum ExportDataset {
    FLEET_DAILY_ROLLUP("fleet_daily_rollup"),
    VEHICLE_DAILY_SNAPSHOT("vehicle_daily_snapshot");

    private final String id;

    ExportDataset(String id) {
        this.id = id;
    }

    public String id() {
        return id;
    }

    /** @throws IllegalArgumentException for a table that is not exported */
    public static ExportDataset parse(String id) {
        return Arrays.stream(values()).filter(d -> d.id.equals(id)).findFirst()
                .orElseThrow(() -> new IllegalArgumentException("not an export dataset: " + id));
    }
}
