package com.company.report.identityreport.domain;

import java.time.LocalDate;

/**
 * One organization on one day (rpt.org_daily_snapshot). The counts cover the whole organization, every
 * branch included, which is why only a caller whose scope contains the organization's root may read it.
 *
 * @param rootTenantPath null when the organization has no root tenant yet
 * @param loggedIn7dCount null: the source has no last_login_at (decision 005)
 */
public record OrgOverview(LocalDate snapshotDate, long organizationId, String displayName, String rootTenantPath,
                          int tenantCount, int branchCount, int vehicleCount, int driverCount, int userCount,
                          int activeUserCount, int neverLoggedInCount, Integer loggedIn7dCount) {
}
