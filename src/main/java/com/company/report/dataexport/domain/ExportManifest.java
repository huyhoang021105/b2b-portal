package com.company.report.dataexport.domain;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

/**
 * What one Parquet file holds, written next to it so the Data team can reconcile it with SQL.
 *
 * @param dataAsOf  finished_at of the last successful build of the day by the dataset's job
 * @param jobRunIds lineage: job_run_id values found on the exported rows
 */
public record ExportManifest(ExportDataset dataset, LocalDate snapshotDate, String scope, long rows,
                             Instant dataAsOf, List<String> jobRunIds, String parquetFile, String sha256) {

    public ExportManifest {
        jobRunIds = List.copyOf(jobRunIds);
    }
}
