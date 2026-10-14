package com.company.report.errorcase.application.port;

import com.company.report.shared.ScopePath;
import com.company.report.shared.application.OperationsUnavailableException;
import com.company.report.errorcase.domain.*;
import java.time.Instant;

public interface ErrorCaseCommandRepository {
    ErrorCase update(String id, ErrorCaseChange change, Instant now);
    default ErrorCase updateAuthorized(String id, ErrorCaseChange change, Instant now, long caller,
            ScopePath requestedScope) {
        throw new OperationsUnavailableException("action list writes require PostgreSQL");
    }
    boolean accept(ErrorOccurrence occurrence, ErrorCaseSla sla);
}
