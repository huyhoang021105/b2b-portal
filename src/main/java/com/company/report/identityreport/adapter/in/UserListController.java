package com.company.report.identityreport.adapter.in;

import com.company.report.access.adapter.in.ReportCallerFilter;
import com.company.report.access.application.usecase.ReportAccessService;
import com.company.report.access.domain.ScopeFilter;
import com.company.report.identityreport.application.usecase.UserListService;
import com.company.report.identityreport.domain.UserListItem;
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

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

/** User accounts of one day inside the caller's scope, one page at a time. No email address, no name. */
@RestController
@RequestMapping("/reports/users")
public class UserListController {

    static final int DEFAULT_LIMIT = 50;

    private final UserListService service;
    private final ReportAccessService access;
    private final ReportMetaService meta;

    public UserListController(UserListService service, ReportAccessService access, ReportMetaService meta) {
        this.service = service;
        this.access = access;
        this.meta = meta;
    }

    @GetMapping
    public ReportResponse<List<Row>> list(@Valid Request request, HttpServletRequest http) {
        ScopeFilter filter = access.filterFor(ReportCallerFilter.requireCaller(http), ScopePath.parse(request.scopePath()));
        UserListService.Page page = service.list(request.date(), filter, request.neverLoggedIn(), request.role(),
                request.cursor(), request.limit() == null ? DEFAULT_LIMIT : request.limit());
        return ReportResponse.page(page.items().stream().map(Row::from).toList(),
                meta.meta(JobNames.USER_DAILY_SNAPSHOT, request.date()), page.nextCursor());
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

            @BindParam("never_logged_in")
            Boolean neverLoggedIn,

            @Pattern(regexp = "^[A-Z_]{1,50}$", message = "role must be an uppercase role code")
            String role,

            @Size(max = 512, message = "cursor is too long")
            String cursor,

            @Min(value = 1, message = "limit must be between 1 and 200")
            @Max(value = 200, message = "limit must be between 1 and 200")
            Integer limit) {
    }

    public record Row(@JsonProperty("user_account_id") long userAccountId,
                      @JsonProperty("organization_id") Long organizationId,
                      @JsonProperty("tenant_path") String tenantPath,
                      @JsonProperty("email_domain") String emailDomain,
                      @JsonProperty("account_active") boolean accountActive,
                      @JsonProperty("role_codes") List<String> roleCodes,
                      @JsonProperty("first_login_at") Instant firstLoginAt,
                      @JsonProperty("last_login_at") Instant lastLoginAt,
                      @JsonProperty("days_since_login") Integer daysSinceLogin,
                      @JsonProperty("membership_status") String membershipStatus) {

        static Row from(UserListItem u) {
            return new Row(u.userAccountId(), u.organizationId(), u.tenantPath(), u.emailDomain(), u.accountActive(),
                    u.roleCodes(), u.firstLoginAt(), u.lastLoginAt(), u.daysSinceLogin(), u.membershipStatus());
        }
    }
}
