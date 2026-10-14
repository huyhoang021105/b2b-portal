package com.company.report.errorcase.adapter.out;

import com.company.report.errorcase.domain.*;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.databind.*;
import java.io.IOException;
import java.security.*;
import java.time.Instant;
import java.util.*;

/** Versioned JSON cursor. Context hash binds filters/policy, and committed revision; this hash is not a signature. */
public class ActionListCursorCodec {
    public static final int MAX_LENGTH = 2048;
    private final ObjectMapper json;
    public ActionListCursorCodec(ObjectMapper json) {
        this.json = json.copy().enable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES,
                DeserializationFeature.FAIL_ON_TRAILING_TOKENS, DeserializationFeature.FAIL_ON_NULL_FOR_PRIMITIVES)
                .enable(JsonParser.Feature.STRICT_DUPLICATE_DETECTION)
                .disable(DeserializationFeature.ACCEPT_FLOAT_AS_INT).disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS);
    }
    public record Payload(int schemaVersion, ActionListSort sort, Instant value, String caseId, String fingerprint) { }
    private record Context(String scope, boolean descendants, List<String> statuses,
            ErrorSeverity severity, String assignee, String component, ActionListSort sort, long revision) { }

    public String encode(ActionListPosition position, ActionListQuery query) {
        return encode(position, query, 0);
    }
    public String encode(ActionListPosition position, ActionListQuery query, long revision) {
        if (position.sort() != query.sort()) throw new IllegalArgumentException("cursor sort mismatch");
        try {
            return Base64.getUrlEncoder().withoutPadding().encodeToString(json.writeValueAsBytes(
                    new Payload(2, position.sort(), position.value(), position.caseId(), fingerprint(query, revision))));
        } catch (JsonProcessingException ex) { throw new IllegalStateException("cannot encode action list cursor", ex); }
    }
    public ActionListPosition decode(String token, ActionListQuery query) {
        return decode(token, query, 0);
    }
    public ActionListPosition decode(String token, ActionListQuery query, long revision) {
        if (token == null || token.isEmpty() || token.length() > MAX_LENGTH) throw invalid();
        try {
            var p = json.readValue(Base64.getUrlDecoder().decode(token), Payload.class);
            if (p == null || p.schemaVersion() != 2 || p.sort() != query.sort()
                    || !Objects.equals(p.fingerprint(), fingerprint(query, revision))) throw invalid();
            if (p.value() != null && (p.value().getNano() % 1000 != 0
                    || p.value().isBefore(Instant.parse("0001-01-01T00:00:00Z"))
                    || p.value().isAfter(Instant.parse("9999-12-31T23:59:59.999999Z")))) throw invalid();
            return new ActionListPosition(p.sort(), p.value(), p.caseId());
        } catch (IOException | IllegalArgumentException ex) { throw invalid(); }
    }
    private String fingerprint(ActionListQuery query, long revision) {
        var context = new Context(query.scope().path().toString(), query.scope().includeDescendants(),
                query.statuses().stream().map(Enum::name).sorted().toList(), query.severity(), query.assignee(), query.component(), query.sort(), revision);
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(json.writeValueAsBytes(context)));
        } catch (NoSuchAlgorithmException | JsonProcessingException ex) { throw new IllegalStateException("cannot fingerprint action list query", ex); }
    }
    private static IllegalArgumentException invalid() { return new IllegalArgumentException("invalid cursor or cursor does not belong to this query"); }
}
