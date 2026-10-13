package com.company.report.bootstrap;

import com.company.report.dataexport.application.usecase.ParquetExportService;
import com.company.report.dataexport.domain.ExportManifest;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;

import java.nio.file.Path;
import java.time.LocalDate;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;

/**
 * One-shot Parquet export, started only when {@code export.parquet.day} is set (no HTTP endpoint):
 * {@code java -jar app.jar --spring.main.web-application-type=none --jobs.run.exit=true
 * --export.parquet.day=2026-09-22 [--export.parquet.scope=vn] [--export.parquet.dir=build/export]}.
 * Whoever can run the app with the DB credentials may export; the scope only narrows what is written.
 */
public class ParquetExportRunner implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(ParquetExportRunner.class);

    private final ParquetExportService service;
    private final String day;
    private final String scope;
    private final List<String> datasets;
    private final Path directory;

    public ParquetExportRunner(ParquetExportService service, String day, String scope, String datasets,
                               String directory) {
        this.service = Objects.requireNonNull(service, "service must not be null");
        this.day = Objects.requireNonNull(day, "day must not be null");
        this.scope = Objects.requireNonNull(scope, "scope must not be null");
        this.datasets = Arrays.stream(datasets.split(",")).map(String::trim).filter(s -> !s.isEmpty()).toList();
        this.directory = Path.of(directory);
    }

    @Override
    public void run(ApplicationArguments args) {
        LocalDate target = LocalDate.parse(day);
        for (String dataset : datasets) {
            ExportManifest m = service.export(dataset, target, scope, directory);
            log.info("parquet exported dataset={} day={} scope={} rows={} data_as_of={} file={} sha256={}",
                    dataset, target, scope, m.rows(), m.dataAsOf(), m.parquetFile(), m.sha256());
        }
    }
}
