package com.company.report.access.application.port;

import com.company.report.access.domain.PermissionGrant;

import java.util.List;

/** Grants of one permission to one user in one country that are in force now (ALLOW and DENY). */
public interface PermissionGrantReader {

    /**
     * Must read on the caller's connection: inside a write transaction the check then sees the same committed
     * grants as the write that follows it.
     */
    List<PermissionGrant> activeGrants(long userAccountId, String permissionCode, String countryCode);
}
