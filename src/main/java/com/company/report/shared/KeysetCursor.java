package com.company.report.shared;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Base64;
import java.util.HexFormat;
import java.util.Objects;

/**
 * Opaque "after this row" position of a keyset-paged report list: the order it belongs to, the sort value and id
 * of the last row returned, and a fingerprint of the query. Refused (IllegalArgumentException, 422) when it is
 * malformed or replayed against another order or query (other scope, scope mode or filter). The fingerprint is not
 * a signature: a client can still move lastValue/lastId to skip or repeat rows, but only inside its own query,
 * because access is checked on every request. Sign it with a server secret if positions must be tamper-proof.
 *
 * @param lastValue sort value of the last row (0 when the order is by id only)
 */
public record KeysetCursor(String order, int lastValue, long lastId, String fingerprint) {

    private static final String SEPARATOR = "|";

    public KeysetCursor {
        Objects.requireNonNull(order, "order must not be null");
        Objects.requireNonNull(fingerprint, "fingerprint must not be null");
    }

    public String encode() {
        String raw = String.join(SEPARATOR, order, Integer.toString(lastValue), Long.toString(lastId), fingerprint);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(raw.getBytes(StandardCharsets.UTF_8));
    }

    public static KeysetCursor decode(String token, String expectedOrder, String expectedFingerprint) {
        KeysetCursor cursor;
        try {
            String[] parts = new String(Base64.getUrlDecoder().decode(token), StandardCharsets.UTF_8).split("\\|", -1);
            if (parts.length != 4) {
                throw new IllegalArgumentException("invalid cursor");
            }
            cursor = new KeysetCursor(parts[0], Integer.parseInt(parts[1]), Long.parseLong(parts[2]), parts[3]);
        } catch (IllegalArgumentException ex) {   // bad base64 or number
            throw new IllegalArgumentException("invalid cursor");
        }
        if (!cursor.order().equals(expectedOrder) || !cursor.fingerprint().equals(expectedFingerprint)) {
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
