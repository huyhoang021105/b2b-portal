package com.company.report.errorcase.domain;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

/**
 * Domain service to detect and aggregate operational errors into deduplicated ErrorCases.
 * Computes deterministic fingerprint without correlation_id or timestamp to prevent incident fragmentation.
 */
public class ErrorCaseDetector {

    public static String computeFingerprint(String tenant, String source, String component,
                                            String errorCode, String resourceType, String resourceId) {
        return hashFingerprint(tenant + ":" + computeFingerprint(source, component, errorCode, resourceType, resourceId));
    }

    public static ErrorCase apply(ErrorCase existing, ErrorOccurrence event) {
        if (existing != null && !Objects.equals(existing.getTenantPath(), event.tenantPath()))
            throw new IllegalArgumentException("cannot aggregate errors across tenants");
        ErrorCase result = apply(existing, event.source(), event.component(), event.errorCode(),
                event.resourceType(), event.resourceId(), event.severity(), event.occurredAt());
        return new ErrorCase(result.getId(), event.fingerprint(), result.getSource(), result.getComponent(),
                result.getErrorCode(), result.getSeverity(), result.getStatus(), result.getOccurrenceCount(),
                result.getFirstSeenAt(), result.getLastSeenAt(), event.tenantPath(), result.getAssigneeUserId(),
                result.getResolutionNote(), result.getDueAt(), result.getResolvedAt(), result.getResolvedBy());
    }

    public static String computeFingerprint(String source,
                                            String component,
                                            String errorCode,
                                            String resourceType,
                                            String resourceId) {
        String rawKey = (source != null ? source : "") + ":" +
                (component != null ? component : "") + ":" +
                (errorCode != null ? errorCode : "") + ":" +
                (resourceType != null ? resourceType : "") + ":" +
                (resourceId != null ? resourceId : "");
        return hashFingerprint(rawKey);
    }

    private static String hashFingerprint(String rawKey) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hash = digest.digest(rawKey.getBytes(StandardCharsets.UTF_8));
            StringBuilder hexString = new StringBuilder();
            for (int i = 0; i < 16; i++) { // 16 bytes = 32 hex chars, matching client_generator.py [:32]
                String hex = Integer.toHexString(0xff & hash[i]);
                if (hex.length() == 1) hexString.append('0');
                hexString.append(hex);
            }
            return hexString.toString();
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 algorithm not available", e);
        }
    }

    public static ErrorCase apply(ErrorCase existingCase,
                                  String source,
                                  String component,
                                  String errorCode,
                                  String resourceType,
                                  String resourceId,
                                  ErrorSeverity severity,
                                  Instant occurredAt) {
        Objects.requireNonNull(occurredAt, "occurredAt must not be null");
        String fp = computeFingerprint(source, component, errorCode, resourceType, resourceId);

        if (existingCase == null) {
            String newId = "ec-" + UUID.randomUUID();
            return new ErrorCase(
                    newId,
                    fp,
                    source != null ? source : "UNKNOWN",
                    component != null ? component : "UNKNOWN",
                    errorCode != null ? errorCode : "UNKNOWN",
                    severity != null ? severity : ErrorSeverity.P2,
                    ErrorCaseStatus.NEW,
                    1L,
                    occurredAt,
                    occurredAt
            );
        }

        return existingCase.withOccurrence(occurredAt, severity);
    }
}
