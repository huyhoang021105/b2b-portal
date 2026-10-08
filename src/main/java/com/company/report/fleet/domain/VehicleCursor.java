package com.company.report.fleet.domain;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Base64;
import java.util.HexFormat;
import java.util.Objects;

/**
 * Keyset position after the last row of a page: the sort value and vehicle_id of that row, plus a fingerprint
 * of the query (day, caller's scope filter, filters, sort). A cursor only continues the query it came from:
 * edited, or replayed with another scope or filter, it is refused. It grants nothing; access is checked on
 * every request anyway.
 *
 * @param lastSortValue unassigned_days of the last row (0 when sorting by vehicle_id)
 */
public record VehicleCursor(VehicleSort sort, int lastSortValue, long lastVehicleId, String fingerprint) {

    private static final String SEPARATOR = "|";

    public VehicleCursor {
        Objects.requireNonNull(sort, "sort must not be null");
        Objects.requireNonNull(fingerprint, "fingerprint must not be null");
    }

    public String encode() {
        String raw = String.join(SEPARATOR, sort.name(), Integer.toString(lastSortValue),
                Long.toString(lastVehicleId), fingerprint);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(raw.getBytes(StandardCharsets.UTF_8));
    }

    /** @throws IllegalArgumentException (422) if the cursor is malformed or belongs to another query */
    public static VehicleCursor decode(String token, VehicleSort expectedSort, String expectedFingerprint) {
        VehicleCursor cursor;
        try {
            String[] parts = new String(Base64.getUrlDecoder().decode(token), StandardCharsets.UTF_8).split("\\|", -1);
            if (parts.length != 4) {
                throw new IllegalArgumentException("invalid cursor");
            }
            cursor = new VehicleCursor(VehicleSort.valueOf(parts[0]), Integer.parseInt(parts[1]),
                    Long.parseLong(parts[2]), parts[3]);
        } catch (IllegalArgumentException ex) {   // bad base64, bad number, unknown sort
            throw new IllegalArgumentException("invalid cursor");
        }
        if (cursor.sort() != expectedSort || !cursor.fingerprint().equals(expectedFingerprint)) {
            throw new IllegalArgumentException("cursor does not belong to this query");
        }
        return cursor;
    }

    /** Short SHA-256 of the query parts, so a cursor cannot be moved to another query. */
    public static String fingerprint(Object... parts) {
        StringBuilder text = new StringBuilder();
        for (Object part : parts) {
            text.append(part).append(SEPARATOR);
        }
        try {
            byte[] hash = MessageDigest.getInstance("SHA-256").digest(text.toString().getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(hash, 0, 8);
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("SHA-256 is required by every JVM", ex);
        }
    }
}
