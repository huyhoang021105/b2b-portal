package com.company.report.ingest.adapter.in;

import com.company.report.ingest.adapter.in.dto.IngestEventRequestDto;
import com.company.report.ingest.adapter.in.dto.IngestEventResponseDto;
import com.company.report.ingest.application.port.IngestEventUseCase;
import com.company.report.ingest.domain.IngestEvent;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/events")
public class IngestEventController {

    private final IngestEventUseCase ingestEventUseCase;
    private final ObjectMapper objectMapper;

    public IngestEventController(IngestEventUseCase ingestEventUseCase, ObjectMapper objectMapper) {
        this.ingestEventUseCase = ingestEventUseCase;
        this.objectMapper = objectMapper;
    }

    @PostMapping
    public ResponseEntity<IngestEventResponseDto> ingestEvent(
            @Valid @RequestBody IngestEventRequestDto requestDto) {
        IngestEvent domainEvent = requestDto.toDomain(objectMapper);
        boolean isNew = ingestEventUseCase.ingest(domainEvent);
        return ResponseEntity.ok(IngestEventResponseDto.of(requestDto.eventId(), isNew));
    }
}
