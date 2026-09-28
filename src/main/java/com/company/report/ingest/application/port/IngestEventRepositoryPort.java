package com.company.report.ingest.application.port;

import com.company.report.ingest.domain.IngestEvent;

public interface IngestEventRepositoryPort {
    /**
     * Saves an ingest event into persistent storage with idempotent upsert (ON CONFLICT DO NOTHING).
     *
     * @param event the event to save
     * @return true if a new record was inserted, false if conflict occurred (duplicate)
     */
    boolean save(IngestEvent event);
}
