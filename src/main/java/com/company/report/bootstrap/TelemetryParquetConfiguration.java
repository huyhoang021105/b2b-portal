package com.company.report.bootstrap;

import com.company.report.dataexport.adapter.out.TelemetryParquetExporter;
import com.company.report.access.application.usecase.ReportAccessService;
import com.company.report.shared.ScopePath;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.*;
import org.springframework.core.env.Environment;
import org.springframework.jdbc.core.JdbcTemplate;
import java.time.LocalDate;
import java.nio.file.Path;

/** CLI only: DB credentials grant operator access; caller identity must also have an active report grant. */
@Configuration
@ConditionalOnProperty(name="export.telemetry.day")
public class TelemetryParquetConfiguration {
    @Bean ApplicationRunner exportTelemetryParquet(JdbcTemplate jdbc,ReportAccessService access,ObjectMapper json,Environment env) {
        return args->{
            var exporter=new TelemetryParquetExporter(jdbc,access,json);
            long caller=Long.parseLong(env.getRequiredProperty("export.telemetry.caller"));
            var scope=ScopePath.parse(env.getRequiredProperty("export.telemetry.scope"));
            var day=LocalDate.parse(env.getRequiredProperty("export.telemetry.day"));
            var dir=Path.of(env.getProperty("export.telemetry.dir","build/export"));
            for(String dataset:env.getProperty("export.telemetry.datasets","telemetry_daily_snapshot,telemetry_daily_rollup").split(","))
                exporter.export(dataset.trim(),caller,scope,day,dir);
        };
    }
}
