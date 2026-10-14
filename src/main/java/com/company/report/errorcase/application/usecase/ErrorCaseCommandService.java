package com.company.report.errorcase.application.usecase;

import com.company.report.shared.ScopePath;
import com.company.report.errorcase.application.port.ErrorCaseCommandRepository;
import com.company.report.errorcase.domain.*;
import java.time.Clock;

public class ErrorCaseCommandService {
    private final ErrorCaseCommandRepository repository;
    private final ErrorCaseSla sla;
    private final Clock clock;
    public ErrorCaseCommandService(ErrorCaseCommandRepository repository, ErrorCaseSla sla, Clock clock) {
        this.repository = repository; this.sla = sla; this.clock = clock;
    }
    public ErrorCase update(String id, ErrorCaseChange change) { return repository.update(id, change, clock.instant()); }
    public ErrorCase updateAuthorized(String id, ErrorCaseChange change, long caller, ScopePath scope) {
        return repository.updateAuthorized(id, change, clock.instant(), caller, scope);
    }
    public boolean accept(ErrorOccurrence occurrence) { return repository.accept(occurrence, sla); }
}
