package com.company.report.unit;

import com.company.report.ingest.adapter.out.InMemoryIngestEventRepositoryAdapter;
import com.company.report.ingest.application.usecase.IngestEventService;
import com.company.report.ingest.domain.EventType;
import com.company.report.ingest.domain.IngestEvent;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class IngestEventServiceTest {

    private InMemoryIngestEventRepositoryAdapter repository;
    private IngestEventService service;

    @BeforeEach
    void setUp() {
        repository = new InMemoryIngestEventRepositoryAdapter();
        service = new IngestEventService(repository);
    }

    @Test
    @DisplayName("Should successfully ingest new event and return true")
    void shouldIngestNewEventSuccessfully() {
        UUID eventId = UUID.randomUUID();
        IngestEvent event = new IngestEvent(
                eventId,
                Instant.now(),
                EventType.TELEMETRY_PING,
                "vn.hanoi.caugiay",
                "{\"vehicle_id\": \"VH01\", \"odometer\": 1200.5}"
        );

        boolean result = service.ingest(event);

        assertTrue(result, "First ingest of event must return true (newly accepted)");
        assertTrue(repository.contains(eventId), "Repository must contain eventId");
        assertEquals(1, repository.count(), "Repository must have exactly 1 event");
    }

    @Test
    @DisplayName("Should handle duplicate eventId idempotently and return false")
    void shouldHandleDuplicateEventIdIdempotently() {
        UUID eventId = UUID.randomUUID();
        IngestEvent event1 = new IngestEvent(
                eventId,
                Instant.now(),
                EventType.OPS_ERROR,
                "vn.hanoi.badinh",
                "{\"source\": \"VEHICLE_COMMAND\", \"error_code\": \"timeout\"}"
        );
        IngestEvent event2 = new IngestEvent(
                eventId,
                Instant.now(),
                EventType.OPS_ERROR,
                "vn.hanoi.badinh",
                "{\"source\": \"VEHICLE_COMMAND\", \"error_code\": \"timeout\"}"
        );

        boolean firstResult = service.ingest(event1);
        boolean secondResult = service.ingest(event2);

        assertTrue(firstResult, "First ingest should succeed as new");
        assertFalse(secondResult, "Second ingest with same event_id should be duplicate (return false)");
        assertEquals(1, repository.count(), "Repository must keep only 1 instance without duplicating");
    }

    @Test
    @DisplayName("Domain IngestEvent should reject null or invalid fields")
    void domainEventShouldRejectInvalidFields() {
        UUID eventId = UUID.randomUUID();
        Instant now = Instant.now();

        assertThrows(NullPointerException.class, () ->
                new IngestEvent(null, now, EventType.OPS_ERROR, "vn", "{}")
        );

        assertThrows(NullPointerException.class, () ->
                new IngestEvent(eventId, null, EventType.OPS_ERROR, "vn", "{}")
        );

        assertThrows(NullPointerException.class, () ->
                new IngestEvent(eventId, now, null, "vn", "{}")
        );

        assertThrows(IllegalArgumentException.class, () ->
                new IngestEvent(eventId, now, EventType.OPS_ERROR, "vn", "   ")
        );
    }
}
