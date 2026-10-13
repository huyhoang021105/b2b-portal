package com.company.report.access.application.usecase;

import com.company.report.access.application.port.PermissionGrantReader;
import com.company.report.access.domain.PermissionDeniedException;
import com.company.report.access.domain.PermissionGrant;
import com.company.report.shared.ScopePath;

import java.util.Objects;
import java.util.regex.Pattern;

/**
 * Write permission on a resource scope, separate from read grants: a report token never implies a write.
 * For PATCH on an Action List case the writer locks the case (SELECT ... FOR UPDATE), returns 404 if it is
 * missing, then calls {@link #require} with the case's tenant inside the same transaction.
 */
public class PermissionChecker {

    /** Permission to change an Action List case (status, assignee, note). */
    public static final String ERROR_CASE_WRITE = "report:error-case:write";

    // Same format as the authz.permission_code check constraint.
    private static final Pattern CODE = Pattern.compile("^[a-z]+(:[a-z\\-_]+){2}$");

    private final PermissionGrantReader grants;

    public PermissionChecker(PermissionGrantReader grants) {
        this.grants = Objects.requireNonNull(grants, "grants must not be null");
    }

    /**
     * Grants are read for the country of {@code scope} (its root label), so a grant recorded under another country
     * never counts, neither as ALLOW nor as DENY.
     *
     * @throws PermissionDeniedException if no ALLOW covers {@code scope} or a DENY does; also when scope is null
     */
    public void require(long userAccountId, String permissionCode, ScopePath scope) {
        if (permissionCode == null || !CODE.matcher(permissionCode).matches()) {
            throw new IllegalArgumentException("malformed permission code: " + permissionCode);
        }
        if (scope == null) {
            throw new PermissionDeniedException();
        }
        String country = scope.segments().get(0);
        if (!PermissionGrant.permits(grants.activeGrants(userAccountId, permissionCode, country), scope)) {
            throw new PermissionDeniedException();
        }
    }
}
