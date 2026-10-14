package com.company.report.errorcase.adapter.in;

import com.company.report.access.adapter.in.ReportCallerFilter;
import com.company.report.errorcase.application.ActionListReadResult;
import com.company.report.errorcase.application.port.ActionListReadPort;
import com.company.report.errorcase.adapter.out.ActionListCursorCodec;
import com.company.report.errorcase.domain.*;
import com.company.report.shared.ScopePath;
import com.company.report.shared.adapter.in.dto.ReportParams;
import com.fasterxml.jackson.databind.PropertyNamingStrategies;
import com.fasterxml.jackson.databind.annotation.JsonNaming;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import org.springframework.http.*;
import org.springframework.web.bind.annotation.*;
import java.time.Instant;
import java.util.List;

@RestController
@RequestMapping("/action-list")
public class ActionListController {
    private final ActionListReadPort reader;
    public ActionListController(ActionListReadPort reader) { this.reader = reader; }
    @GetMapping public ResponseEntity<Response> list(@Valid Request request, HttpServletRequest http) {
        var filters = new ActionListFilters(ActionListHttpFilters.statuses(request.status()), request.severity(),
                request.assignee(), request.component(), request.sort());
        var read = reader.read(ReportCallerFilter.requireCaller(http), ScopePath.parse(request.scopePath()), filters,
                request.cursor(), request.pageSize() == null ? 50 : request.pageSize());
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(Response.from(read));
    }
    public record Request(
            @NotBlank @Pattern(regexp=ReportParams.SCOPE_PATH_REGEX) @BindParam("scope_path") String scopePath,
            String status, ErrorSeverity severity, String assignee, String component, ActionListSort sort,
            @Size(max=ActionListCursorCodec.MAX_LENGTH) String cursor,
            @Min(1) @Max(200) @BindParam("page_size") Integer pageSize) { }
    public record Response(List<ErrorCaseResponse> data, Meta meta) {
        static Response from(ActionListReadResult read) {
            return new Response(read.items().stream().map(ErrorCaseResponse::fromDomain).toList(),
                    new Meta(read.version().committedAt(), Instant.now(), read.version().revision(), read.nextCursor(),
                            read.readTransactionStartedAt(), read.version().revision()));
        }
    }
    @JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
    public record Meta(Instant dataAsOf, Instant generatedAt, Long revision, String nextCursor,
            Instant readTransactionStartedAt, Long datasetVersion) { }
}
