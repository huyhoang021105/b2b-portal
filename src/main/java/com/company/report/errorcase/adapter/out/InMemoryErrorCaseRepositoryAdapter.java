package com.company.report.errorcase.adapter.out;

import com.company.report.errorcase.application.port.ErrorCaseRepositoryPort;
import com.company.report.errorcase.domain.ErrorCase;
import com.company.report.access.domain.ScopeFilter;
import com.company.report.shared.ScopePath;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

public class InMemoryErrorCaseRepositoryAdapter implements ErrorCaseRepositoryPort {

    private final List<ErrorCase> store = new CopyOnWriteArrayList<>();

    public InMemoryErrorCaseRepositoryAdapter() {}

    public InMemoryErrorCaseRepositoryAdapter(List<ErrorCase> seedData) {
        if (seedData != null) {
            this.store.addAll(seedData);
        }
    }

    @Override
    public List<ErrorCase> findScoped(ScopeFilter filter, String component) {
        return store.stream().filter(c -> c.getTenantPath() != null && filter.covers(ScopePath.parse(c.getTenantPath())))
                .filter(c -> component == null || component.isBlank() || component.equals(c.getComponent())).toList();
    }

    @Override
    public List<ErrorCase> findAll() {
        return Collections.unmodifiableList(new ArrayList<>(store));
    }

    @Override
    public List<ErrorCase> findByComponent(String component) {
        return store.stream()
                .filter(ec -> ec.getComponent().equalsIgnoreCase(component))
                .toList();
    }

    @Override
    public java.util.Optional<ErrorCase> findByFingerprint(String fingerprint) {
        return store.stream()
                .filter(ec -> ec.getFingerprint().equals(fingerprint) &&
                        ec.getStatus() != com.company.report.errorcase.domain.ErrorCaseStatus.RESOLVED &&
                        ec.getStatus() != com.company.report.errorcase.domain.ErrorCaseStatus.WONT_FIX)
                .findFirst();
    }

    @Override
    public void save(ErrorCase errorCase) {
        store.removeIf(ec -> ec.getId().equals(errorCase.getId()));
        store.add(errorCase);
    }
}
