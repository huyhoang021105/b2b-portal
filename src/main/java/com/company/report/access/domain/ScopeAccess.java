package com.company.report.access.domain;

import com.company.report.shared.ScopePath;

import java.util.Comparator;
import java.util.List;
import java.util.Objects;

/**
 * Turns the caller's grants and the scope named in the request into the filter a report query applies.
 * The request can only narrow what the grants allow, never widen it:
 * <ul>
 *   <li>SELF_AND_CHILDREN on N: the request must be N or under it; rows {@code <@ request}.</li>
 *   <li>SELF_ONLY on N: the request must be exactly N; rows {@code = N}, children excluded.</li>
 *   <li>GLOBAL: any request; rows {@code <@ request}.</li>
 * </ul>
 * When several grants permit the request the widest wins (a caller with both SELF_ONLY and SELF_AND_CHILDREN on
 * the same node sees the children). No permitting grant: {@link ScopeAccessDeniedException}.
 */
public final class ScopeAccess {

    private ScopeAccess() {
    }

    public static ScopeFilter resolve(List<ScopeGrant> grants, ScopePath requested) {
        Objects.requireNonNull(grants, "grants must not be null");
        Objects.requireNonNull(requested, "requested must not be null");
        ScopeGrant best = grants.stream()
                .filter(g -> g.permits(requested))
                .max(Comparator.comparingInt(g -> reach(g.mode())))
                .orElseThrow(() -> new ScopeAccessDeniedException(requested.toString()));
        return new ScopeFilter(requested, best.mode() != ScopeMode.SELF_ONLY);
    }

    private static int reach(ScopeMode mode) {
        return switch (mode) {
            case SELF_ONLY -> 0;
            case SELF_AND_CHILDREN -> 1;
            case GLOBAL -> 2;
        };
    }
}
