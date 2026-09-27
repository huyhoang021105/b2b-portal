package com.company.report.errorcase.adapter.in;

import com.company.report.errorcase.application.port.ErrorCaseQueryUseCase;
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

    public ErrorCaseController(ErrorCaseQueryUseCase queryUseCase) {
        this.queryUseCase = queryUseCase;
    }

    @GetMapping
    public ResponseEntity<List<ErrorCaseResponse>> listErrorCases(
            @RequestParam(name = "component", required = false) String component) {
        var domainCases = (component != null && !component.isBlank())
                ? queryUseCase.findByComponent(component)
                : queryUseCase.listErrorCases();

        var responseList = domainCases.stream()
                .map(ErrorCaseResponse::fromDomain)
                .toList();
        return ResponseEntity.ok(responseList);
    }
}
