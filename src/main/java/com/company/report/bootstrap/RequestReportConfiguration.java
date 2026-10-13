package com.company.report.bootstrap;

import com.company.report.requestreport.adapter.out.PostgresRequestReportQueryAdapter;
import com.company.report.requestreport.application.port.RequestReportQueryPort;
import com.company.report.requestreport.application.usecase.RequestReportService;
import com.company.report.requestreport.domain.*;
import com.company.report.shared.application.OperationsUnavailableException;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.JdbcTemplate;
import java.util.List;
import java.util.Optional;

@Configuration
public class RequestReportConfiguration {
    @Bean public RequestReportService requestReportService(Optional<JdbcTemplate> jdbc) {
        RequestReportQueryPort queries = jdbc.<RequestReportQueryPort>map(db ->
                new PostgresRequestReportQueryAdapter(db, ReportApiConfiguration.QUERY_TIMEOUT_SECONDS))
                .orElseGet(() -> new RequestReportQueryPort() {
                    public List<RequestHourlyMetric> hourly(RequestReportQuery query, int limit) {
                        throw new OperationsUnavailableException("request reports require PostgreSQL");
                    }
                    public List<RequestErrorMetric> topErrors(RequestReportQuery query, int limit) {
                        throw new OperationsUnavailableException("request reports require PostgreSQL");
                    }
                });
        return new RequestReportService(queries);
    }
}
