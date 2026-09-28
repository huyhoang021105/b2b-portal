package com.company.report.unit;

import com.company.report.ingest.adapter.in.IngestEventController;
import com.company.report.ingest.application.port.IngestEventUseCase;
import com.company.report.shared.adapter.in.GlobalExceptionHandler;
import com.company.report.shared.adapter.in.TraceIdFilter;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.util.UUID;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class IngestEventControllerTest {

    private MockMvc mockMvc;
    private IngestEventUseCase useCase;
    private ObjectMapper objectMapper;

    @BeforeEach
    void setUp() {
        useCase = mock(IngestEventUseCase.class);
        objectMapper = new ObjectMapper().registerModule(new JavaTimeModule());
        IngestEventController controller = new IngestEventController(useCase, objectMapper);

        mockMvc = MockMvcBuilders.standaloneSetup(controller)
                .setControllerAdvice(new GlobalExceptionHandler())
                .addFilters(new TraceIdFilter())
                .build();
    }

    @Test
    @DisplayName("POST /api/v1/events with valid payload should return HTTP 200 and ACCEPTED")
    void shouldReturn200WhenPayloadValid() throws Exception {
        when(useCase.ingest(any())).thenReturn(true);
        UUID eventId = UUID.randomUUID();

        String body = """
                {
                  "event_id": "%s",
                  "occurred_at": "2026-09-23T10:00:00Z",
                  "event_type": "telemetry.ping",
                  "tenant_path": "vn.hanoi.caugiay",
                  "payload": {
                    "vehicle_id": "VH01",
                    "odometer": 15000.5,
                    "soh": 96.5,
                    "cell_temp_max": 35.0,
                    "revision": 1
                  }
                }
                """.formatted(eventId);

        mockMvc.perform(post("/api/v1/events")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("ACCEPTED"))
                .andExpect(jsonPath("$.event_id").value(eventId.toString()))
                .andExpect(jsonPath("$.is_duplicate").value(false));

        verify(useCase, times(1)).ingest(any());
    }

    @Test
    @DisplayName("POST /api/v1/events with duplicate event_id should return HTTP 200 and DUPLICATE_ACCEPTED")
    void shouldReturn200WhenDuplicateEvent() throws Exception {
        when(useCase.ingest(any())).thenReturn(false);
        UUID eventId = UUID.randomUUID();

        String body = """
                {
                  "event_id": "%s",
                  "occurred_at": "2026-09-23T10:00:00Z",
                  "event_type": "ops.error",
                  "tenant_path": "vn.hanoi.caugiay",
                  "payload": {
                    "source": "VEHICLE_COMMAND",
                    "component": "fleet",
                    "error_code": "timeout"
                  }
                }
                """.formatted(eventId);

        mockMvc.perform(post("/api/v1/events")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("DUPLICATE_ACCEPTED"))
                .andExpect(jsonPath("$.event_id").value(eventId.toString()))
                .andExpect(jsonPath("$.is_duplicate").value(true));
    }

    @Test
    @DisplayName("POST /api/v1/events missing required event_id should return HTTP 422 with trace_id envelope")
    void shouldReturn422WhenEventIdMissing() throws Exception {
        String invalidBody = """
                {
                  "occurred_at": "2026-09-23T10:00:00Z",
                  "event_type": "telemetry.ping",
                  "payload": {"vehicle_id": "VH01"}
                }
                """;

        mockMvc.perform(post("/api/v1/events")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(invalidBody))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.status").value(422))
                .andExpect(jsonPath("$.error").value("Unprocessable Entity"))
                .andExpect(jsonPath("$.trace_id").isNotEmpty())
                .andExpect(jsonPath("$.errors").isArray());
    }

    @Test
    @DisplayName("POST /api/v1/events with invalid event_type should return HTTP 422")
    void shouldReturn422WhenEventTypeInvalid() throws Exception {
        UUID eventId = UUID.randomUUID();
        String invalidBody = """
                {
                  "event_id": "%s",
                  "occurred_at": "2026-09-23T10:00:00Z",
                  "event_type": "unknown.unsupported.event",
                  "payload": {"data": 123}
                }
                """.formatted(eventId);

        mockMvc.perform(post("/api/v1/events")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(invalidBody))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.status").value(422))
                .andExpect(jsonPath("$.trace_id").isNotEmpty())
                .andExpect(jsonPath("$.message").value("Unsupported event_type: unknown.unsupported.event"));
    }
}
