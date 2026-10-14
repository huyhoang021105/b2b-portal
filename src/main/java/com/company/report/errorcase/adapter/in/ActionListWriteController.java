package com.company.report.errorcase.adapter.in;

import com.company.report.access.adapter.in.ReportCallerFilter;
import com.company.report.errorcase.application.usecase.ErrorCaseCommandService;
import com.company.report.shared.ScopePath;
import com.company.report.shared.adapter.in.dto.ReportParams;
import com.company.report.shared.adapter.in.web.TraceIdFilter;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.slf4j.MDC;
import org.springframework.http.*;
import org.springframework.web.bind.annotation.*;
import java.util.UUID;

@RestController
@RequestMapping("/action-list")
public class ActionListWriteController {
    private final ErrorCaseCommandService commands;
    public ActionListWriteController(ErrorCaseCommandService commands) { this.commands = commands; }

    @PatchMapping("/{id}")
    public ResponseEntity<ErrorCaseResponse> update(@PathVariable String id,
            @RequestParam(name="scope_path", required=false) String scope,
            @RequestHeader("Idempotency-Key") UUID requestId, @Valid @RequestBody ErrorCaseUpdateRequest body,
            HttpServletRequest http) {
        long caller = ReportCallerFilter.requireCaller(http);
        if (scope == null || !scope.matches(ReportParams.SCOPE_PATH_REGEX))
            throw new IllegalArgumentException("scope_path is required and must be a lowercase ltree path with at most 8 levels");
        var change = body.command(requestId, "user-account:" + caller, MDC.get(TraceIdFilter.MDC_KEY));
        var result = commands.updateAuthorized(id, change, caller, ScopePath.parse(scope));
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(ErrorCaseResponse.fromDomain(result));
    }
}
