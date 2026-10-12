package com.company.report.errorcase.application.port;

import com.company.report.errorcase.domain.ErrorCase;
import com.company.report.access.domain.ScopeFilter;

import java.util.List;

public interface ErrorCaseQueryUseCase {
    List<ErrorCase> listErrorCases(ScopeFilter filter, String component);
    List<ErrorCase> listErrorCases();
    List<ErrorCase> findByComponent(String component);
}
