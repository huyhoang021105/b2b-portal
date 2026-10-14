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
    @Bean public com.company.report.requestreport.application.port.RequestReportReadPort requestReportReader(
            Optional<JdbcTemplate> jdbc, RequestReportService service,
            com.company.report.access.application.usecase.ReportAccessService access,
            com.company.report.shared.application.port.DatasetVersionReader versions,
            com.company.report.shared.application.port.ReportCache cache, com.fasterxml.jackson.databind.ObjectMapper json) {
        if(jdbc.isPresent()) return new com.company.report.requestreport.adapter.out.PostgresRequestReportReader(jdbc.get(),access,service,versions,cache,json);
        return new com.company.report.requestreport.application.port.RequestReportReadPort() {
            public com.company.report.requestreport.application.RequestReadResult<RequestHourlyMetric> hourly(long caller,com.company.report.shared.ScopePath scope,java.time.Instant from,java.time.Instant to,String component,String route) {
                throw new OperationsUnavailableException("request reports require PostgreSQL");
            }
            public com.company.report.requestreport.application.RequestReadResult<RequestErrorMetric> topErrors(long caller,com.company.report.shared.ScopePath scope,java.time.Instant from,java.time.Instant to,String component,String route,int limit) {
                throw new OperationsUnavailableException("request reports require PostgreSQL");
            }
        };
    }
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
