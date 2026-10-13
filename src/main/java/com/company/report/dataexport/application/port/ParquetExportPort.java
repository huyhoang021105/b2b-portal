package com.company.report.dataexport.application.port;

import com.company.report.dataexport.domain.ExportDataset;
import com.company.report.dataexport.domain.ExportManifest;
import com.company.report.shared.ScopePath;

import java.nio.file.Path;
import java.time.LocalDate;

public interface ParquetExportPort {

    /**
     * Writes the rows of {@code day} under {@code scope} (the node and its descendants) to a Parquet file and a
     * manifest in {@code directory}. Rows and data_as_of come from one database snapshot.
     *
     * @throws IllegalStateException when the dataset's job has no successful build of {@code day}
     */
    ExportManifest export(ExportDataset dataset, LocalDate day, ScopePath scope, Path directory);
}
