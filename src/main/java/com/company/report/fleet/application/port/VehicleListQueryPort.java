package com.company.report.fleet.application.port;

import com.company.report.access.domain.ScopeFilter;
import com.company.report.fleet.domain.VehicleCursor;
import com.company.report.fleet.domain.VehicleListItem;
import com.company.report.fleet.domain.VehicleSort;
import com.company.report.fleet.domain.VehicleStatus;

import java.time.LocalDate;
import java.util.List;

public interface VehicleListQueryPort {

    /**
     * Up to {@code limit} vehicles of {@code day} visible through {@code filter}, in {@code sort} order, strictly
     * after {@code after} (null: from the start).
     *
     * @param unassignedOver keep only unassigned_days &gt; this; null: no such filter
     * @param status         keep only this status; null: any
     */
    List<VehicleListItem> page(LocalDate day, ScopeFilter filter, Integer unassignedOver, VehicleStatus status,
                               VehicleSort sort, VehicleCursor after, int limit);
}
