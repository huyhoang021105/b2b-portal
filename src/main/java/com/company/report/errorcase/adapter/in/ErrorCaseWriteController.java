package com.company.report.errorcase.adapter.in;

import com.company.report.errorcase.application.usecase.ErrorCaseCommandService;
import com.company.report.shared.adapter.in.web.OperatorCredentialFilter;
import com.company.report.shared.adapter.in.web.TraceIdFilter;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.slf4j.MDC;
import org.springframework.web.bind.annotation.*;
import java.util.UUID;

@RestController
public class ErrorCaseWriteController {
    private final ErrorCaseCommandService commands;
    public ErrorCaseWriteController(ErrorCaseCommandService commands) { this.commands = commands; }
    @PatchMapping("/error-cases/{id}")
    public ErrorCaseResponse update(@PathVariable String id, @RequestHeader("Idempotency-Key") UUID requestId,
            @Valid @RequestBody ErrorCaseUpdateRequest body, HttpServletRequest request) {
        String actor = OperatorCredentialFilter.requireActor(request,true);
        return ErrorCaseResponse.fromDomain(commands.update(id, body.command(requestId, actor, MDC.get(TraceIdFilter.MDC_KEY))));
    }
}
