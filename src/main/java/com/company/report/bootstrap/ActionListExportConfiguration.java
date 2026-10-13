package com.company.report.bootstrap;

import com.company.report.access.application.usecase.ReportAccessService;
import com.company.report.errorcase.adapter.out.PostgresActionListExportAdapter;
import com.company.report.errorcase.adapter.out.PostgresActionListQueryAdapter;
import com.company.report.errorcase.application.port.ActionListExportPort;
import com.company.report.errorcase.application.usecase.ActionListExportService;
import com.company.report.errorcase.domain.ActionListExportLimits;
import com.company.report.shared.application.OperationsUnavailableException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.JdbcTemplate;
import java.time.Duration;
import java.util.Optional;

@Configuration
public class ActionListExportConfiguration {
    @Bean public ActionListExportLimits actionListExportLimits(
            @Value("${reports.action-list-export.max-rows:10000}") int rows,
            @Value("${reports.action-list-export.max-bytes:8388608}") int bytes,
            @Value("${reports.action-list-export.timeout:PT30S}") Duration timeout,
            @Value("${reports.action-list-export.query-timeout:PT5S}") Duration queryTimeout) {
        return new ActionListExportLimits(rows, bytes, timeout, queryTimeout);
    }

    @Bean public ActionListExportService actionListExportService(Optional<JdbcTemplate> jdbc,
            ReportAccessService access, ActionListExportLimits limits) {
        ActionListExportPort exports = jdbc.<ActionListExportPort>map(db -> new PostgresActionListExportAdapter(
                db, access, new PostgresActionListQueryAdapter(db, (int) ((limits.queryTimeout().toMillis() + 999) / 1000)), limits))
                .orElseGet(() -> (caller, scope, filters) -> { throw new OperationsUnavailableException("CSV export requires PostgreSQL"); });
        return new ActionListExportService(exports);
    }
}
