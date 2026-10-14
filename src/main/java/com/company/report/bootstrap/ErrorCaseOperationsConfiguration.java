package com.company.report.bootstrap;

import com.company.report.access.application.usecase.PermissionChecker;
import com.company.report.access.application.usecase.ReportAccessService;
import com.company.report.errorcase.adapter.out.PostgresErrorCaseCommands;
import com.company.report.errorcase.application.port.ErrorCaseCommandRepository;
import com.company.report.errorcase.application.usecase.ErrorCaseCommandService;
import com.company.report.errorcase.domain.*;
import com.company.report.shared.application.OperationsUnavailableException;
import com.company.report.shared.adapter.in.web.OperatorCredentialFilter;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.properties.*;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import java.time.*;
import java.util.*;

@Configuration
@EnableConfigurationProperties(ErrorCaseOperationsConfiguration.SlaProperties.class)
public class ErrorCaseOperationsConfiguration {
    @ConfigurationProperties("error-cases.sla")
    public record SlaProperties(Map<ErrorSeverity,Integer> hours, Map<String,CalendarProperties> calendars) {
        public ErrorCaseSla policy() {
            Map<String,BusinessCalendar> values = new HashMap<>();
            if (calendars != null) calendars.forEach((tenant, config) -> values.put(tenant, config.calendar()));
            return new ErrorCaseSla(hours == null ? Map.of() : hours,values);
        }
    }
    public record CalendarProperties(String timezone, Set<DayOfWeek> workingDays, List<String> windows, Set<LocalDate> holidays) {
        BusinessCalendar calendar() {
            return new BusinessCalendar(ZoneId.of(timezone), workingDays, windows.stream().map(value -> {
                String[] times = value.split("-",-1);
                if (times.length != 2) throw new IllegalArgumentException("invalid business window");
                return new BusinessCalendar.Window(LocalTime.parse(times[0]),LocalTime.parse(times[1]));
            }).toList(), holidays == null ? Set.of() : holidays);
        }
    }
    @Bean public ErrorCaseCommandService errorCaseCommands(Optional<JdbcTemplate> jdbc, SlaProperties properties, ObjectMapper json,
            ReportAccessService access,
            PermissionChecker permissions) {
        ErrorCaseCommandRepository repository = jdbc.<ErrorCaseCommandRepository>map(db -> new PostgresErrorCaseCommands(db,
                new DataSourceTransactionManager(db.getDataSource()),json,access,permissions)).orElseGet(() -> new ErrorCaseCommandRepository() {
            public ErrorCase update(String id, ErrorCaseChange change, Instant now) { throw new OperationsUnavailableException(); }
            public boolean accept(ErrorOccurrence occurrence, ErrorCaseSla sla) { throw new OperationsUnavailableException(); }
        });
        return new ErrorCaseCommandService(repository,properties.policy(),Clock.systemUTC());
    }
    @Bean public FilterRegistrationBean<OperatorCredentialFilter> operatorCredentials(ObjectMapper json,
            @Value("${operations.error-case-token:}") String errorToken,
            @Value("${operations.backfill-token:}") String backfillToken) {
        var registration = new FilterRegistrationBean<>(new OperatorCredentialFilter(errorToken,backfillToken,json));
        registration.setOrder(Integer.MIN_VALUE + 1);
        return registration;
    }
}
