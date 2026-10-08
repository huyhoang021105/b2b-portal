package com.company.report.identityreport.application.usecase;

import com.company.report.access.domain.ScopeFilter;
import com.company.report.identityreport.application.port.UserListQueryPort;
import com.company.report.identityreport.domain.UserListItem;
import com.company.report.shared.KeysetCursor;

import java.time.LocalDate;
import java.util.List;
import java.util.Objects;

/** GET /reports/users: one page of users by user_account_id and the cursor of the next page. */
public class UserListService {

    public static final int MAX_LIMIT = 200;
    private static final String ORDER = "USER_ACCOUNT_ID";

    private final UserListQueryPort queryPort;

    public UserListService(UserListQueryPort queryPort) {
        this.queryPort = Objects.requireNonNull(queryPort, "queryPort must not be null");
    }

    /** @throws IllegalArgumentException (422) for a limit outside 1..200 or a cursor of another query */
    public Page list(LocalDate day, ScopeFilter filter, Boolean neverLoggedIn, String role, String cursorToken,
                     int limit) {
        Objects.requireNonNull(day, "day must not be null");
        Objects.requireNonNull(filter, "filter must not be null");
        if (limit < 1 || limit > MAX_LIMIT) {
            throw new IllegalArgumentException("limit must be between 1 and " + MAX_LIMIT);
        }
        String fingerprint = KeysetCursor.fingerprint(day, filter.path(), filter.includeDescendants(), neverLoggedIn, role);
        Long after = cursorToken == null ? null : KeysetCursor.decode(cursorToken, ORDER, fingerprint).lastId();

        List<UserListItem> rows = queryPort.page(day, filter, neverLoggedIn, role, after, limit + 1);
        if (rows.size() <= limit) {
            return new Page(rows, null);
        }
        List<UserListItem> items = List.copyOf(rows.subList(0, limit));
        long lastId = items.get(limit - 1).userAccountId();
        return new Page(items, new KeysetCursor(ORDER, 0, lastId, fingerprint).encode());
    }

    /** @param nextCursor null on the last page */
    public record Page(List<UserListItem> items, String nextCursor) {
    }
}
