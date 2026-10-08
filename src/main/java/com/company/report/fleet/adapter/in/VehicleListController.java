package com.company.report.fleet.adapter.in;

import com.company.report.access.adapter.in.ReportCallerFilter;
import com.company.report.access.application.usecase.ReportAccessService;
import com.company.report.access.domain.ScopeFilter;
import com.company.report.fleet.application.usecase.VehicleListService;
import com.company.report.fleet.domain.VehicleListItem;
import com.company.report.fleet.domain.VehicleSort;
import com.company.report.fleet.domain.VehicleStatus;
import com.company.report.shared.ScopePath;
import com.company.report.shared.adapter.in.dto.ReportResponse;
import com.company.report.shared.application.JobNames;
import com.company.report.shared.application.ReportMetaService;
import com.fasterxml.jackson.annotation.JsonProperty;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.BindParam;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;
import java.util.List;

/** Vehicles of one day inside the caller's scope, one page at a time (meta.next_cursor). */
@RestController
@RequestMapping("/reports/vehicles")
public class VehicleListController {

    static final int DEFAULT_LIMIT = 50;

    private final VehicleListService service;
    private final ReportAccessService access;
    private final ReportMetaService meta;

    public VehicleListController(VehicleListService service, ReportAccessService access, ReportMetaService meta) {
        this.service = service;
        this.access = access;
        this.meta = meta;
    }

    @GetMapping
    public ReportResponse<List<Row>> list(@Valid Request request, HttpServletRequest http) {
        ScopeFilter filter = access.filterFor(ReportCallerFilter.requireCaller(http), ScopePath.parse(request.scopePath()));
        VehicleListService.Page page = service.list(new VehicleListService.Query(request.date(), filter,
                        request.unassignedOver(), request.status() == null ? null : VehicleStatus.valueOf(request.status()),
                        VehicleSort.parse(request.sort())),
                request.cursor(), request.limit() == null ? DEFAULT_LIMIT : request.limit());
        return ReportResponse.page(page.items().stream().map(Row::from).toList(),
                meta.meta(JobNames.FLEET_VEHICLE_SNAPSHOT, request.date()), page.nextCursor());
    }

    public record Request(
            @NotNull(message = "date is required (YYYY-MM-DD)")
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
            LocalDate date,

            @NotBlank(message = "scope_path is required")
            @Pattern(regexp = "^[a-z0-9_]{1,64}(\\.[a-z0-9_]{1,64}){0,7}$",
                    message = "scope_path must be lowercase dot-separated labels, e.g. vn.xanh_ha_noi")
            @BindParam("scope_path")
            String scopePath,

            @Min(value = 0, message = "unassigned_over must not be negative")
            @BindParam("unassigned_over")
            Integer unassignedOver,

            @Pattern(regexp = "^(OPERATIONAL|MAINTENANCE|RETIRED)$", message = "status must be OPERATIONAL, MAINTENANCE or RETIRED")
            String status,

            String sort,

            @Size(max = 512, message = "cursor is too long")
            String cursor,

            @Min(value = 1, message = "limit must be between 1 and 200")
            @Max(value = 200, message = "limit must be between 1 and 200")
            Integer limit) {
    }

    public record Row(@JsonProperty("vehicle_id") long vehicleId,
                      @JsonProperty("vin") String vin,
                      @JsonProperty("license_plate") String licensePlate,
                      @JsonProperty("status") VehicleStatus status,
                      @JsonProperty("owning_tenant_path") String owningTenantPath,
                      @JsonProperty("branch_path") String branchPath,
                      @JsonProperty("driver_id") Long driverId,
                      @JsonProperty("unassigned_days") int unassignedDays,
                      @JsonProperty("is_new") boolean isNew,
                      @JsonProperty("status_changed") boolean statusChanged) {

        static Row from(VehicleListItem v) {
            return new Row(v.vehicleId(), v.vin(), v.licensePlate(), v.status(), v.owningTenantPath(), v.branchPath(),
                    v.driverId(), v.unassignedDays(), v.isNew(), v.statusChanged());
        }
    }
}
