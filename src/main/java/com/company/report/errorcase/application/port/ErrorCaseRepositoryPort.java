package com.company.report.errorcase.application.port;

import com.company.report.errorcase.domain.ErrorCase;

import java.util.List;

public interface ErrorCaseRepositoryPort {
    List<ErrorCase> findAll();
    List<ErrorCase> findByComponent(String component);
    java.util.Optional<ErrorCase> findByFingerprint(String fingerprint);
    void save(ErrorCase errorCase);
}
