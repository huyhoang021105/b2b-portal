package com.company.report.errorcase.application.port;

import com.company.report.errorcase.domain.ErrorCase;
import com.company.report.access.domain.ScopeFilter;

import java.util.List;

public interface ErrorCaseRepositoryPort {
    List<ErrorCase> findScoped(ScopeFilter filter, String component);
    List<ErrorCase> findAll();
    List<ErrorCase> findByComponent(String component);
    java.util.Optional<ErrorCase> findByFingerprint(String fingerprint);
    void save(ErrorCase errorCase);
}
