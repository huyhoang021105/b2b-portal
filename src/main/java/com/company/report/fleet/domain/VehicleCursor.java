package com.company.report.fleet.domain;

import com.company.report.shared.KeysetCursor;

import java.util.Objects;

/**
 * Keyset position after the last row of a vehicles page (see {@link KeysetCursor}, which does the encoding):
 * the sort, the unassigned_days and vehicle_id of that row, and a fingerprint of the query (day, caller's scope
 * filter, filters, sort).
 *
 * @param lastSortValue unassigned_days of the last row (0 when sorting by vehicle_id)
 */
public record VehicleCursor(VehicleSort sort, int lastSortValue, long lastVehicleId, String fingerprint) {

    public VehicleCursor {
        Objects.requireNonNull(sort, "sort must not be null");
        Objects.requireNonNull(fingerprint, "fingerprint must not be null");
    }

    public String encode() {
        return new KeysetCursor(sort.name(), lastSortValue, lastVehicleId, fingerprint).encode();
    }

    /** @throws IllegalArgumentException (422) if the cursor is malformed or belongs to another query */
    public static VehicleCursor decode(String token, VehicleSort expectedSort, String expectedFingerprint) {
        KeysetCursor cursor = KeysetCursor.decode(token, expectedSort.name(), expectedFingerprint);
        return new VehicleCursor(expectedSort, cursor.lastValue(), cursor.lastId(), cursor.fingerprint());
    }

    public static String fingerprint(Object... parts) {
        return KeysetCursor.fingerprint(parts);
    }
}
