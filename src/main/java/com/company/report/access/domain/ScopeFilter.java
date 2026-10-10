package com.company.report.access.domain;

import com.company.report.shared.ScopePath;

import java.util.Objects;

/**
 * The only scope condition a report query may apply, built by {@link ScopeAccess} and never from request
 * strings. {@code includeDescendants}: {@code scope_path <@ :path}; otherwise {@code scope_path = :path}.
 */
public record ScopeFilter(ScopePath path, boolean includeDescendants) {

    public ScopeFilter {
        Objects.requireNonNull(path, "path must not be null");
    }

    /** Whether a row at {@code scope} is visible through this filter (same rule as the SQL). */
    public boolean covers(ScopePath scope) {
        return includeDescendants ? scope.startsWith(path) : scope.equals(path);
    }
}
