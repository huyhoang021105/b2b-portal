package com.company.report.dataexport.application.usecase;

import com.company.report.dataexport.application.port.ParquetExportPort;
import com.company.report.dataexport.domain.ExportDataset;
import com.company.report.dataexport.domain.ExportManifest;
import com.company.report.shared.ScopePath;

import java.nio.file.Path;
import java.time.LocalDate;
import java.util.Objects;

/** Parquet export run by an operator (no HTTP endpoint): validates the request, then exports one day. */
public class ParquetExportService {

    private final ParquetExportPort exporter;

    public ParquetExportService(ParquetExportPort exporter) {
        this.exporter = Objects.requireNonNull(exporter, "exporter must not be null");
    }

    /** @throws IllegalArgumentException for an unknown dataset or a scope that is not an ltree path */
    public ExportManifest export(String dataset, LocalDate day, String scope, Path directory) {
        Objects.requireNonNull(day, "day must not be null");
        Objects.requireNonNull(scope, "scope must not be null");
        Objects.requireNonNull(directory, "directory must not be null");
        return exporter.export(ExportDataset.parse(dataset), day, ScopePath.parse(scope), directory);
    }
}
