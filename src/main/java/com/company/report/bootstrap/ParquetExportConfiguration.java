package com.company.report.bootstrap;

import com.company.report.dataexport.adapter.out.DuckDbParquetExporter;
import com.company.report.dataexport.application.usecase.ParquetExportService;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.JdbcTemplate;

/** Parquet export for the Data team: only wired for a one-shot run with export.parquet.day set. */
@Configuration
@ConditionalOnProperty(prefix = "export.parquet", name = "day")
public class ParquetExportConfiguration {

    @Bean
    public ParquetExportRunner parquetExportRunner(JdbcTemplate jdbc, ObjectMapper json,
            @Value("${export.parquet.day}") String day,
            @Value("${export.parquet.scope:vn}") String scope,
            @Value("${export.parquet.datasets:fleet_daily_rollup,vehicle_daily_snapshot}") String datasets,
            @Value("${export.parquet.dir:build/export}") String directory) {
        return new ParquetExportRunner(new ParquetExportService(new DuckDbParquetExporter(jdbc, json)),
                day, scope, datasets, directory);
    }
}
