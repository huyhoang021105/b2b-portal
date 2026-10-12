package com.company.report.errorcase.adapter.in;

import com.company.report.errorcase.application.port.ErrorCaseQueryUseCase;
import com.company.report.access.adapter.in.ReportCallerFilter;
import com.company.report.access.application.usecase.ReportAccessService;
import com.company.report.shared.ScopePath;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/reports/error-cases")
public class ErrorCaseController {

    private final ErrorCaseQueryUseCase queryUseCase;
    private final ReportAccessService access;

    public ErrorCaseController(ErrorCaseQueryUseCase queryUseCase, ReportAccessService access) {
        this.queryUseCase = queryUseCase;
        this.access = access;
    }

    @GetMapping
    public ResponseEntity<List<ErrorCaseResponse>> listErrorCases(
            @RequestParam("scope_path") String scopePath,
            @RequestParam(name = "component", required = false) String component, HttpServletRequest http) {
        if (!scopePath.matches("[a-z0-9_]{1,64}(\\.[a-z0-9_]{1,64}){0,7}"))
            throw new IllegalArgumentException("scope_path must be a lowercase ltree path with at most 8 levels");
        var filter = access.filterFor(ReportCallerFilter.requireCaller(http), ScopePath.parse(scopePath));
        var domainCases = queryUseCase.listErrorCases(filter, component);

        var responseList = domainCases.stream()
                .map(ErrorCaseResponse::fromDomain)
                .toList();
        return ResponseEntity.ok(responseList);
    }
}
