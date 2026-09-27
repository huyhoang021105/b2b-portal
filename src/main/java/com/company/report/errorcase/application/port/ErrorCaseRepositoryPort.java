package com.company.report.errorcase.application.port;

import com.company.report.errorcase.domain.ErrorCase;

import java.util.List;

public interface ErrorCaseRepositoryPort {
    List<ErrorCase> findAll();
    List<ErrorCase> findByComponent(String component);
    void save(ErrorCase errorCase);
}
