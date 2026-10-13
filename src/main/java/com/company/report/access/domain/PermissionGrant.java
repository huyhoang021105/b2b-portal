package com.company.report.access.domain;

import com.company.report.shared.ScopePath;

import java.util.List;
import java.util.Objects;

/** One direct grant of a permission to a user on a tenant subtree (authz.user_permission_grant). */
public record PermissionGrant(ScopePath scope, boolean allow) {

    public PermissionGrant {
        Objects.requireNonNull(scope, "scope must not be null");
    }

    public static PermissionGrant allow(ScopePath scope) {
        return new PermissionGrant(scope, true);
    }

    public static PermissionGrant deny(ScopePath scope) {
        return new PermissionGrant(scope, false);
    }

    /**
     * Whether the grants allow acting on {@code target}: some ALLOW covers it and no DENY does (DENY wins).
     * Coverage is the subtree, label by label. A null target (a case without tenant) is never allowed.
     */
    public static boolean permits(List<PermissionGrant> grants, ScopePath target) {
        if (target == null) {
            return false;
        }
        boolean allowed = false;
        for (PermissionGrant grant : grants) {
            if (target.startsWith(grant.scope())) {
                if (!grant.allow()) {
                    return false;
                }
                allowed = true;
            }
        }
        return allowed;
    }
}
