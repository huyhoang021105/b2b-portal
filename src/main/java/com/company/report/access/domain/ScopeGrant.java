package com.company.report.access.domain;

import com.company.report.shared.ScopePath;

import java.util.Objects;

/** One active role assignment of the caller: a scope node and how far below it the caller may read. */
public record ScopeGrant(ScopePath node, ScopeMode mode) {

    public ScopeGrant {
        Objects.requireNonNull(node, "node must not be null");
        Objects.requireNonNull(mode, "mode must not be null");
    }

    /** Whether this grant lets the caller read {@code requested}. Label by label: vn.ha_noi_2 is not under vn.ha_noi. */
    public boolean permits(ScopePath requested) {
        return switch (mode) {
            case GLOBAL -> true;
            case SELF_AND_CHILDREN -> requested.startsWith(node);
            case SELF_ONLY -> requested.equals(node);
        };
    }
}
