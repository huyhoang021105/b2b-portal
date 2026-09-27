package com.company.report.ingest.application.usecase;

import com.company.report.ingest.application.port.IngestEventRepositoryPort;
import com.company.report.ingest.application.port.IngestEventUseCase;
import com.company.report.ingest.domain.IngestEvent;

import java.util.Objects;

public class IngestEventService implements IngestEventUseCase {

    private final IngestEventRepositoryPort repositoryPort;

    public IngestEventService(IngestEventRepositoryPort repositoryPort) {
        this.repositoryPort = Objects.requireNonNull(repositoryPort, "repositoryPort must not be null");
    }

    @Override
    public boolean ingest(IngestEvent event) {
        Objects.requireNonNull(event, "event must not be null");
        return repositoryPort.save(event);
    }
}
