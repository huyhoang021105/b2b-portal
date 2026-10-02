package com.company.report.fleet.application.port;

import com.company.report.fleet.domain.VehicleState;

import java.time.LocalDate;
import java.util.List;

public interface VehicleStateSourcePort {

    /**
     * State of every vehicle present at the end of {@code day} (Asia/Ho_Chi_Minh): the last valid
     * vehicle.state.changed event before (day+1) 00:00, minus vehicles deleted before the day started
     * (decision 008 D1). Throws {@link IllegalStateException} if a vehicle's tenant is not in rpt.dim_tenant.
     */
    List<VehicleState> statesAt(LocalDate day);
}
