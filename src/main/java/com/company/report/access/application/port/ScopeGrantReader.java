package com.company.report.access.application.port;

import com.company.report.access.domain.ScopeGrant;

import java.time.Instant;
import java.util.List;

/** Read side of authz.user_role_assignment. */
public interface ScopeGrantReader {

    /** Grants of {@code userAccountId} in force at {@code at}: active, not revoked, effective_from <= at < effective_until. */
    List<ScopeGrant> activeGrants(long userAccountId, Instant at);
}
