package com.company.report.errorcase.application.port;

import com.company.report.errorcase.domain.*;
import java.time.Instant;

public interface ErrorCaseCommandRepository {
    ErrorCase update(String id, ErrorCaseChange change, Instant now);
    boolean accept(ErrorOccurrence occurrence, ErrorCaseSla sla);
}
