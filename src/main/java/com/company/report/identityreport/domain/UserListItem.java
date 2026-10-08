package com.company.report.identityreport.domain;

import java.time.Instant;
import java.util.List;

/**
 * One user account on one day (rpt.user_daily_snapshot) as the report API shows it: the email domain only and
 * no display name, so no personal data leaves through the report API.
 */
public record UserListItem(long userAccountId, Long organizationId, String tenantPath, String emailDomain,
                           boolean accountActive, List<String> roleCodes, Instant firstLoginAt, Instant lastLoginAt,
                           Integer daysSinceLogin, String membershipStatus) {

    public UserListItem {
        roleCodes = List.copyOf(roleCodes);
    }
}
