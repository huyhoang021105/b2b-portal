package com.company.report.shared;

import java.util.List;
import java.util.regex.Pattern;

/**
 * ScopePath Value Object: a node in the tenant tree ({@code identity.tenant.tenant_path}).
 * Mirrors Postgres {@code ltree}: dot-separated labels, each {@code [A-Za-z0-9_]+},
 * capped at 8 levels ({@code tenant_depth_check} on {@code identity.tenant}).
 */
public record ScopePath(List<String> segments) {

    private static final String SEPARATOR = ".";
    private static final int MAX_DEPTH = 8;
    private static final Pattern LABEL = Pattern.compile("^[A-Za-z0-9_]+$");

    public ScopePath {
        if (segments == null || segments.isEmpty()) {
            throw new IllegalArgumentException("ScopePath requires at least one segment");
        }
        segments = List.copyOf(segments);
        if (segments.size() > MAX_DEPTH) {
            throw new IllegalArgumentException("ScopePath exceeds max depth of " + MAX_DEPTH);
        }
        for (String segment : segments) {
            if (segment == null || !LABEL.matcher(segment).matches()) {
                throw new IllegalArgumentException("Invalid ScopePath label: " + segment);
            }
        }
    }

    public static ScopePath of(String... segments) {
        return new ScopePath(List.of(segments));
    }

    public static ScopePath parse(String path) {
        return new ScopePath(List.of(path.split("\\.")));
    }

    /** True when {@code this} is {@code prefix} or one of its descendants (ltree {@code <@}). */
    public boolean startsWith(ScopePath prefix) {
        if (prefix.segments().size() > segments.size()) {
            return false;
        }
        return segments.subList(0, prefix.segments().size()).equals(prefix.segments());
    }

    @Override
    public String toString() {
        return String.join(SEPARATOR, segments);
    }
}
