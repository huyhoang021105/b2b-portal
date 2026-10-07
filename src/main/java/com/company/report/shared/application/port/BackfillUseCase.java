package com.company.report.shared.application.port;

import java.time.LocalDate;
import java.util.*;

public interface BackfillUseCase {
    record Command(String job, LocalDate from, LocalDate to, String key, String actor, String traceId) {}
    record Step(UUID runId, String job, LocalDate day, List<UUID> dataRunIds) {}
    record Result(UUID operationId, String status, LocalDate from, LocalDate requestedTo,
                  LocalDate expandedTo, List<Step> steps) {}
    Result execute(Command command);
}
