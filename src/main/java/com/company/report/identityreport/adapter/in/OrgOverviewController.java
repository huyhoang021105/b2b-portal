package com.company.report.identityreport.adapter.in;

import com.company.report.access.adapter.in.ReportCallerFilter;
import com.company.report.access.application.usecase.ReportAccessService;
import com.company.report.access.domain.ScopeFilter;
import com.company.report.identityreport.application.usecase.OrgOverviewService;
import com.company.report.identityreport.domain.OrgOverview;
import com.company.report.shared.ScopePath;
import com.company.report.shared.adapter.in.dto.ReportResponse;
import com.company.report.shared.application.JobNames;
import com.company.report.shared.application.ReportMetaService;
import com.fasterxml.jackson.annotation.JsonProperty;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.BindParam;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;
import java.util.List;

/** Organizations of one day whose root tenant lies inside the caller's scope. */
@RestController
@RequestMapping("/reports/org-overview")
public class OrgOverviewController {

    private final OrgOverviewService service;
    private final ReportAccessService access;
    private final ReportMetaService meta;

    public OrgOverviewController(OrgOverviewService service, ReportAccessService access, ReportMetaService meta) {
        this.service = service;
        this.access = access;
        this.meta = meta;
    }

    @GetMapping
    public ReportResponse<List<Row>> overview(@Valid Request request, HttpServletRequest http) {
        ScopeFilter filter = access.filterFor(ReportCallerFilter.requireCaller(http), ScopePath.parse(request.scopePath()));
        List<Row> rows = service.overview(request.date(), filter).stream().map(Row::from).toList();
        return ReportResponse.of(rows, meta.meta(JobNames.ORG_DAILY_SNAPSHOT, request.date()));
    }

    public record Request(
            @NotNull(message = "date is required (YYYY-MM-DD)")
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
            LocalDate date,

            @NotBlank(message = "scope_path is required")
            @Pattern(regexp = "^[a-z0-9_]{1,64}(\\.[a-z0-9_]{1,64}){0,7}$",
                    message = "scope_path must be lowercase dot-separated labels, e.g. vn.xanh_ha_noi")
            @BindParam("scope_path")
            String scopePath) {
    }

    public record Row(@JsonProperty("snapshot_date") LocalDate snapshotDate,
                      @JsonProperty("organization_id") long organizationId,
                      @JsonProperty("display_name") String displayName,
                      @JsonProperty("root_tenant_path") String rootTenantPath,
                      @JsonProperty("tenant_count") int tenantCount,
                      @JsonProperty("branch_count") int branchCount,
                      @JsonProperty("vehicle_count") int vehicleCount,
                      @JsonProperty("driver_count") int driverCount,
                      @JsonProperty("user_count") int userCount,
                      @JsonProperty("active_user_count") int activeUserCount,
                      @JsonProperty("never_logged_in_count") int neverLoggedInCount,
                      @JsonProperty("logged_in_7d_count") Integer loggedIn7dCount) {

        static Row from(OrgOverview o) {
            return new Row(o.snapshotDate(), o.organizationId(), o.displayName(), o.rootTenantPath(), o.tenantCount(),
                    o.branchCount(), o.vehicleCount(), o.driverCount(), o.userCount(), o.activeUserCount(),
                    o.neverLoggedInCount(), o.loggedIn7dCount());
        }
    }
}
