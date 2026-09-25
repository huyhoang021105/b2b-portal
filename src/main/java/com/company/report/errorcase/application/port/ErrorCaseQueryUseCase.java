package com.company.report.errorcase.application.port;

import com.company.report.errorcase.domain.ErrorCase;

import java.util.List;

public interface ErrorCaseQueryUseCase {
    List<ErrorCase> listErrorCases();
    List<ErrorCase> findByComponent(String component);
}
