package com.company.report.access.application.usecase;

import com.company.report.access.application.port.ScopeGrantReader;
import com.company.report.access.domain.ScopeAccess;
import com.company.report.access.domain.ScopeFilter;
import com.company.report.shared.ScopePath;

import java.time.Clock;
import java.util.Objects;

/** The scope filter a report endpoint applies for the authenticated caller and the scope it asked for. */
public class ReportAccessService {

    private final ScopeGrantReader grants;
    private final Clock clock;

    public ReportAccessService(ScopeGrantReader grants, Clock clock) {
        this.grants = Objects.requireNonNull(grants, "grants must not be null");
        this.clock = Objects.requireNonNull(clock, "clock must not be null");
    }

    /** @throws com.company.report.access.domain.ScopeAccessDeniedException if no grant in force covers it */
    public ScopeFilter filterFor(long userAccountId, ScopePath requested) {
        return ScopeAccess.resolve(grants.activeGrants(userAccountId, clock.instant()), requested);
    }
}
