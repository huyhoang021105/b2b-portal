package com.company.report.unit;

import com.company.report.access.domain.ScopeFilter;
import com.company.report.fleet.application.port.VehicleListQueryPort;
import com.company.report.fleet.application.usecase.VehicleListService;
import com.company.report.fleet.application.usecase.VehicleListService.Page;
import com.company.report.fleet.application.usecase.VehicleListService.Query;
import com.company.report.fleet.domain.VehicleListItem;
import com.company.report.fleet.domain.VehicleSort;
import com.company.report.fleet.domain.VehicleStatus;
import com.company.report.shared.ScopePath;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.stream.IntStream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

class VehicleListServiceTest {

    private static final LocalDate DAY = LocalDate.of(2026, 9, 22);
    private static final ScopeFilter XANH = new ScopeFilter(ScopePath.parse("vn.xanh_ha_noi"), true);
    /** 7 vehicles, unassigned_days 3,1,3,0,2,3,1 for ids 1..7 (ties on purpose). */
    private static final List<VehicleListItem> FLEET = IntStream.rangeClosed(1, 7)
            .mapToObj(id -> item(id, new int[]{3, 1, 3, 0, 2, 3, 1}[id - 1])).toList();

    /** Keyset over FLEET, the same contract as the SQL adapter. */
    private final VehicleListQueryPort port = (day, filter, over, status, sort, after, limit) -> {
        Comparator<VehicleListItem> order = switch (sort) {
            case VEHICLE_ID -> Comparator.comparingLong(VehicleListItem::vehicleId);
            case UNASSIGNED_DAYS -> Comparator.comparingInt(VehicleListItem::unassignedDays)
                    .thenComparingLong(VehicleListItem::vehicleId);
            case UNASSIGNED_DAYS_DESC -> Comparator.comparingInt(VehicleListItem::unassignedDays).reversed()
                    .thenComparingLong(VehicleListItem::vehicleId);
        };
        VehicleListItem boundary = after == null ? null : item(after.lastVehicleId(), after.lastSortValue());
        return FLEET.stream().sorted(order)
                .filter(v -> boundary == null || order.compare(v, boundary) > 0)
                .limit(limit).toList();
    };
    private final VehicleListService service = new VehicleListService(port);

    @Test
    @DisplayName("walking every page returns every vehicle once, in order, and the last page has no cursor")
    void pagesCoverEverythingOnce() {
        for (VehicleSort sort : VehicleSort.values()) {
            List<Long> seen = new ArrayList<>();
            String cursor = null;
            int pages = 0;
            do {
                Page page = service.list(new Query(DAY, XANH, null, null, sort), cursor, 3);
                page.items().forEach(v -> seen.add(v.vehicleId()));
                cursor = page.nextCursor();
                pages++;
            } while (cursor != null);
            assertEquals(7, seen.size(), sort + " no duplicate, none missing");
            assertEquals(7, seen.stream().distinct().count(), sort.toString());
            assertEquals(3, pages, sort.toString());
        }
    }

    @Test
    @DisplayName("-unassigned_days: longest first, ties by vehicle_id, across the page boundary")
    void descendingOrderWithTies() {
        Page first = service.list(new Query(DAY, XANH, null, null, VehicleSort.UNASSIGNED_DAYS_DESC), null, 2);
        Page second = service.list(new Query(DAY, XANH, null, null, VehicleSort.UNASSIGNED_DAYS_DESC), first.nextCursor(), 2);

        assertEquals(List.of(1L, 3L), first.items().stream().map(VehicleListItem::vehicleId).toList());
        assertEquals(List.of(6L, 5L), second.items().stream().map(VehicleListItem::vehicleId).toList());
    }

    @Test
    @DisplayName("a cursor edited, or replayed with another scope, mode, filter or sort, is refused (422)")
    void cursorOnlyContinuesItsQuery() {
        String cursor = service.list(new Query(DAY, XANH, null, null, VehicleSort.VEHICLE_ID), null, 2).nextCursor();

        assertThrows(IllegalArgumentException.class, () -> service.list(new Query(DAY,
                new ScopeFilter(ScopePath.parse("vn.gsm_sai_gon"), true), null, null, VehicleSort.VEHICLE_ID), cursor, 2));
        assertThrows(IllegalArgumentException.class, () -> service.list(new Query(DAY,
                new ScopeFilter(ScopePath.parse("vn.xanh_ha_noi"), false), null, null, VehicleSort.VEHICLE_ID), cursor, 2));
        assertThrows(IllegalArgumentException.class, () -> service.list(new Query(DAY, XANH, 7, null,
                VehicleSort.VEHICLE_ID), cursor, 2));
        assertThrows(IllegalArgumentException.class, () -> service.list(new Query(DAY, XANH, null, null,
                VehicleSort.UNASSIGNED_DAYS), cursor, 2));
        assertThrows(IllegalArgumentException.class, () -> service.list(new Query(DAY, XANH, null, null,
                VehicleSort.VEHICLE_ID), cursor + "x", 2));
        assertThrows(IllegalArgumentException.class, () -> service.list(new Query(DAY, XANH, null, null,
                VehicleSort.VEHICLE_ID), "not-base64-%%", 2));
    }

    @Test
    @DisplayName("limit outside 1..200 and sort outside the whitelist are refused; a short result has no cursor")
    void limitsAndWhitelist() {
        Query query = new Query(DAY, XANH, null, null, VehicleSort.VEHICLE_ID);
        assertThrows(IllegalArgumentException.class, () -> service.list(query, null, 0));
        assertThrows(IllegalArgumentException.class, () -> service.list(query, null, 201));
        assertNull(service.list(query, null, 200).nextCursor());

        assertEquals(VehicleSort.VEHICLE_ID, VehicleSort.parse(null));
        assertEquals(VehicleSort.UNASSIGNED_DAYS_DESC, VehicleSort.parse("-unassigned_days"));
        assertThrows(IllegalArgumentException.class, () -> VehicleSort.parse("vin"));
        assertThrows(IllegalArgumentException.class, () -> VehicleSort.parse("vehicle_id; DROP TABLE x"));
    }

    private static VehicleListItem item(long id, int unassignedDays) {
        return new VehicleListItem(id, "RLLV" + id, null, VehicleStatus.OPERATIONAL, "vn.xanh_ha_noi", null,
                null, unassignedDays, false, false);
    }
}
