package com.company.report.identityreport.application.port;

import com.company.report.access.domain.ScopeFilter;
import com.company.report.identityreport.domain.UserListItem;

import java.time.LocalDate;
import java.util.List;

public interface UserListQueryPort {

    /**
     * Up to {@code limit} users of {@code day} whose tenant_path is visible through {@code filter}, by
     * user_account_id, after {@code afterUserId} (null: from the start). Users with no tenant are never listed.
     *
     * @param neverLoggedIn true: only users who never logged in; null: no such filter
     * @param role          only users holding this role code; null: any
     */
    List<UserListItem> page(LocalDate day, ScopeFilter filter, Boolean neverLoggedIn, String role, Long afterUserId,
                            int limit);
}
