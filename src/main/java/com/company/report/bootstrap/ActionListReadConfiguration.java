package com.company.report.bootstrap;

import com.company.report.access.application.usecase.ReportAccessService;
import com.company.report.errorcase.adapter.out.*;
import com.company.report.errorcase.application.port.ActionListReadPort;
import com.company.report.errorcase.application.usecase.ActionListService;
import com.company.report.shared.application.OperationsUnavailableException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.context.annotation.*;
import org.springframework.jdbc.core.JdbcTemplate;
import java.util.Optional;

@Configuration
public class ActionListReadConfiguration {
    @Bean public ActionListReadPort actionListReader(Optional<JdbcTemplate> jdbc, ReportAccessService access, ObjectMapper json) {
        return jdbc.<ActionListReadPort>map(db -> new PostgresActionListReader(db, access,
                new ActionListService(new PostgresActionListQueryAdapter(db, ReportApiConfiguration.QUERY_TIMEOUT_SECONDS)),
                new ActionListCursorCodec(json))).orElseGet(() -> (caller,scope,filters,cursor,size) -> {
                    throw new OperationsUnavailableException("action list requires PostgreSQL");
                });
    }
}
