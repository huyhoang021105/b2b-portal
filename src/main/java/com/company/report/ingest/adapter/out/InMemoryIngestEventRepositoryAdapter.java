package com.company.report.ingest.adapter.out;

import com.company.report.ingest.application.port.IngestEventRepositoryPort;
import com.company.report.ingest.domain.IngestEvent;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public class InMemoryIngestEventRepositoryAdapter implements IngestEventRepositoryPort {

    private final Map<UUID, IngestEvent> storage = new ConcurrentHashMap<>();

    @Override
    public boolean save(IngestEvent event) {
        return storage.putIfAbsent(event.eventId(), event) == null;
    }

    public boolean contains(UUID eventId) {
        return storage.containsKey(eventId);
    }

    public int count() {
        return storage.size();
    }

    public void clear() {
        storage.clear();
    }
}
