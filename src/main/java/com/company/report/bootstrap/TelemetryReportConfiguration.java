package com.company.report.bootstrap;

import com.company.report.access.application.usecase.ReportAccessService;
import com.company.report.shared.ScopePath;
import com.company.report.shared.application.OperationsUnavailableException;
import com.company.report.shared.application.port.DatasetVersionReader;
import com.company.report.shared.application.port.ReportCache;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.company.report.telemetry.adapter.out.*;
import com.company.report.telemetry.application.TelemetryReadResult;
import com.company.report.telemetry.application.port.TelemetryReportReadPort;
import com.company.report.telemetry.application.usecase.TelemetryDayService;
import com.company.report.telemetry.domain.*;
import org.springframework.context.annotation.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.*;
import org.springframework.jdbc.core.JdbcTemplate;
import java.time.LocalDate;
import java.util.*;

@Configuration
public class TelemetryReportConfiguration {
    @Bean @ConditionalOnProperty(name="reports.telemetry.materialized",havingValue="true")
    public TelemetryViewRefresher telemetryViewRefresher(JdbcTemplate jdbc) { return new TelemetryViewRefresher(jdbc); }
    @Bean public TelemetryReportReadPort telemetryReportReader(Optional<JdbcTemplate> jdbc,
            ReportAccessService access, DatasetVersionReader versions, ReportCache cache, ObjectMapper json,
            @Value("${reports.telemetry.materialized:false}") boolean materialized) {
        return jdbc.<TelemetryReportReadPort>map(db -> {
            var view=new TelemetryViewRefresher(db);
            return new PostgresTelemetryReportReader(db,access,versions,
                new TelemetryDayService(new PostgresTelemetryDayQueryAdapter(db,ReportApiConfiguration.QUERY_TIMEOUT_SECONDS,
                    day->materialized && view.current(day)!=null)),cache,json,day->materialized?view.current(day):null);
        })
                .orElseGet(() -> new TelemetryReportReadPort() {
                    public TelemetryReadResult<TelemetryDayMetric> daily(long caller, ScopePath scope, LocalDate day) {
                        throw new OperationsUnavailableException("telemetry reports require PostgreSQL");
                    }
                    public TelemetryReadResult<List<TelemetryVehicleItem>> vehicles(long caller, ScopePath scope,
                            LocalDate day, TelemetryStatus status, String cursor, int size) {
                        throw new OperationsUnavailableException("telemetry reports require PostgreSQL");
                    }
                });
    }
}
