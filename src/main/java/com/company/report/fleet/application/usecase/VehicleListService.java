package com.company.report.fleet.application.usecase;

import com.company.report.access.domain.ScopeFilter;
import com.company.report.fleet.application.port.VehicleListQueryPort;
import com.company.report.fleet.domain.VehicleCursor;
import com.company.report.fleet.domain.VehicleListItem;
import com.company.report.fleet.domain.VehicleSort;
import com.company.report.fleet.domain.VehicleStatus;

import java.time.LocalDate;
import java.util.List;
import java.util.Objects;

/** GET /reports/vehicles: one page of vehicles and the cursor of the next page (keyset, no OFFSET). */
public class VehicleListService {

    public static final int MAX_LIMIT = 200;

    private final VehicleListQueryPort queryPort;

    public VehicleListService(VehicleListQueryPort queryPort) {
        this.queryPort = Objects.requireNonNull(queryPort, "queryPort must not be null");
    }

    /**
     * @param cursorToken the next_cursor of the previous page, null for the first page
     * @throws IllegalArgumentException (422) for a limit outside 1..200 or a cursor of another query
     */
    public Page list(Query query, String cursorToken, int limit) {
        Objects.requireNonNull(query, "query must not be null");
        if (limit < 1 || limit > MAX_LIMIT) {
            throw new IllegalArgumentException("limit must be between 1 and " + MAX_LIMIT);
        }
        String fingerprint = VehicleCursor.fingerprint(query.day(), query.filter().path(),
                query.filter().includeDescendants(), query.unassignedOver(), query.status(), query.sort());
        VehicleCursor after = cursorToken == null ? null : VehicleCursor.decode(cursorToken, query.sort(), fingerprint);

        List<VehicleListItem> rows = queryPort.page(query.day(), query.filter(), query.unassignedOver(),
                query.status(), query.sort(), after, limit + 1);
        if (rows.size() <= limit) {
            return new Page(rows, null);
        }
        List<VehicleListItem> items = List.copyOf(rows.subList(0, limit));
        VehicleListItem last = items.get(limit - 1);
        int sortValue = query.sort() == VehicleSort.VEHICLE_ID ? 0 : last.unassignedDays();
        return new Page(items, new VehicleCursor(query.sort(), sortValue, last.vehicleId(), fingerprint).encode());
    }

    public record Query(LocalDate day, ScopeFilter filter, Integer unassignedOver, VehicleStatus status,
                        VehicleSort sort) {
        public Query {
            Objects.requireNonNull(day, "day must not be null");
            Objects.requireNonNull(filter, "filter must not be null");
            Objects.requireNonNull(sort, "sort must not be null");
            if (unassignedOver != null && unassignedOver < 0) {
                throw new IllegalArgumentException("unassigned_over must not be negative");
            }
        }
    }

    /** @param nextCursor null on the last page */
    public record Page(List<VehicleListItem> items, String nextCursor) {
    }
}
