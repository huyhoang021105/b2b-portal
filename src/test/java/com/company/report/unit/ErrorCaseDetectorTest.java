package com.company.report.unit;

import com.company.report.errorcase.domain.ErrorCase;
import com.company.report.errorcase.domain.ErrorCaseDetector;
import com.company.report.errorcase.domain.ErrorCaseStatus;
import com.company.report.errorcase.domain.ErrorSeverity;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.Instant;

import static org.junit.jupiter.api.Assertions.*;

class ErrorCaseDetectorTest {

    @Test
    @DisplayName("computeFingerprint produces deterministic 32-char hex string")
    void shouldProduceDeterministicFingerprint() {
        String fp1 = ErrorCaseDetector.computeFingerprint(
                "VEHICLE_COMMAND", "fleet", "iot_gateway_timeout", "VEHICLE", "0K8Z4M2Q7VH001"
        );
        String fp2 = ErrorCaseDetector.computeFingerprint(
                "VEHICLE_COMMAND", "fleet", "iot_gateway_timeout", "VEHICLE", "0K8Z4M2Q7VH001"
        );

        assertNotNull(fp1);
        assertEquals(32, fp1.length());
        assertEquals(fp1, fp2);
    }

    @Test
    @DisplayName("computeFingerprint differs for different resource or error codes")
    void shouldProduceDifferentFingerprintsForDifferentInputs() {
        String fp1 = ErrorCaseDetector.computeFingerprint(
                "VEHICLE_COMMAND", "fleet", "iot_gateway_timeout", "VEHICLE", "0K8Z4M2Q7VH001"
        );
        String fp2 = ErrorCaseDetector.computeFingerprint(
                "VEHICLE_COMMAND", "fleet", "device_unreachable", "VEHICLE", "0K8Z4M2Q7VH001"
        );
        String fp3 = ErrorCaseDetector.computeFingerprint(
                "VEHICLE_COMMAND", "fleet", "iot_gateway_timeout", "VEHICLE", "0K8Z4M2Q7VH002"
        );

        assertNotEquals(fp1, fp2);
        assertNotEquals(fp1, fp3);
    }

    @Test
    @DisplayName("apply with null existing case creates NEW case with occurrence = 1")
    void shouldCreateNewCaseWhenNoneExists() {
        Instant now = Instant.parse("2026-09-23T02:15:00Z");
        ErrorCase newCase = ErrorCaseDetector.apply(
                null, "VEHICLE_COMMAND", "fleet", "iot_gateway_timeout", "VEHICLE", "0K8Z4M2Q7VH001",
                ErrorSeverity.P1, now
        );

        assertNotNull(newCase);
        assertEquals(ErrorCaseStatus.NEW, newCase.getStatus());
        assertEquals(1, newCase.getOccurrenceCount());
        assertEquals(now, newCase.getFirstSeenAt());
        assertEquals(now, newCase.getLastSeenAt());
    }

    @Test
    @DisplayName("apply with existing open case increments occurrence and updates lastSeenAt")
    void shouldIncrementOccurrenceForExistingOpenCase() {
        Instant t1 = Instant.parse("2026-09-23T02:00:00Z");
        Instant t2 = Instant.parse("2026-09-23T02:30:00Z");

        ErrorCase initial = ErrorCaseDetector.apply(
                null, "VEHICLE_COMMAND", "fleet", "iot_gateway_timeout", "VEHICLE", "0K8Z4M2Q7VH001",
                ErrorSeverity.P1, t1
        );
        ErrorCase updated = ErrorCaseDetector.apply(
                initial, "VEHICLE_COMMAND", "fleet", "iot_gateway_timeout", "VEHICLE", "0K8Z4M2Q7VH001",
                ErrorSeverity.P1, t2
        );

        assertEquals(ErrorCaseStatus.NEW, updated.getStatus());
        assertEquals(2, updated.getOccurrenceCount());
        assertEquals(t1, updated.getFirstSeenAt());
        assertEquals(t2, updated.getLastSeenAt());
    }

    @Test
    @DisplayName("apply with RESOLVED case reopens the case with status REOPENED")
    void shouldReopenResolvedCaseUponNewOccurrence() {
        Instant t1 = Instant.parse("2026-09-23T02:00:00Z");
        Instant t2 = Instant.parse("2026-09-23T04:00:00Z");

        ErrorCase resolvedCase = new ErrorCase(
                "ec-101",
                "fp-101",
                "VEHICLE_COMMAND",
                "fleet",
                "iot_gateway_timeout",
                ErrorSeverity.P1,
                ErrorCaseStatus.RESOLVED,
                10,
                t1,
                t1
        );

        ErrorCase reopened = ErrorCaseDetector.apply(
                resolvedCase, "VEHICLE_COMMAND", "fleet", "iot_gateway_timeout", "VEHICLE", "0K8Z4M2Q7VH001",
                ErrorSeverity.P1, t2
        );

        assertEquals(ErrorCaseStatus.REOPENED, reopened.getStatus());
        assertEquals(11, reopened.getOccurrenceCount());
        assertEquals(t1, reopened.getFirstSeenAt());
        assertEquals(t2, reopened.getLastSeenAt());
    }
}
