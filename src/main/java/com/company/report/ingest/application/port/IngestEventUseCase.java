package com.company.report.ingest.application.port;

import com.company.report.ingest.domain.IngestEvent;

public interface IngestEventUseCase {
    /**
     * Ingests an event into the reporting system.
     *
     * @param event the domain ingest event
     * @return true if the event was newly stored, false if it was already processed (duplicate/idempotent)
     */
    boolean ingest(IngestEvent event);
}
