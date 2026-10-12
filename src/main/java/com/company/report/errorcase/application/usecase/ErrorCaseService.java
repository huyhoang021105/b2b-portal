package com.company.report.errorcase.application.usecase;

import com.company.report.errorcase.application.port.ErrorCaseQueryUseCase;
import com.company.report.errorcase.application.port.ErrorCaseRepositoryPort;
import com.company.report.errorcase.domain.ErrorCase;
import com.company.report.access.domain.ScopeFilter;

import java.util.List;
import java.util.Objects;

public class ErrorCaseService implements ErrorCaseQueryUseCase {

    private final ErrorCaseRepositoryPort repositoryPort;

    public ErrorCaseService(ErrorCaseRepositoryPort repositoryPort) {
        this.repositoryPort = Objects.requireNonNull(repositoryPort, "repositoryPort must not be null");
    }

    @Override
    public List<ErrorCase> listErrorCases(ScopeFilter filter, String component) {
        return repositoryPort.findScoped(filter, component);
    }

    @Override
    public List<ErrorCase> listErrorCases() {
        return repositoryPort.findAll();
    }

    @Override
    public List<ErrorCase> findByComponent(String component) {
        return repositoryPort.findByComponent(component);
    }
}
