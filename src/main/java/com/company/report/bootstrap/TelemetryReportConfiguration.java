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
import org.springframework.jdbc.core.JdbcTemplate;
import java.time.LocalDate;
import java.util.*;

@Configuration
public class TelemetryReportConfiguration {
    @Bean public TelemetryReportReadPort telemetryReportReader(Optional<JdbcTemplate> jdbc,
            ReportAccessService access, DatasetVersionReader versions, ReportCache cache, ObjectMapper json) {
        return jdbc.<TelemetryReportReadPort>map(db -> new PostgresTelemetryReportReader(db, access, versions,
                new TelemetryDayService(new PostgresTelemetryDayQueryAdapter(db, ReportApiConfiguration.QUERY_TIMEOUT_SECONDS)), cache, json))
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
