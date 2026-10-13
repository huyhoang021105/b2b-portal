package com.company.report.errorcase.adapter.in;

import com.company.report.access.adapter.in.ReportCallerFilter;
import com.company.report.errorcase.adapter.out.ActionListCsvRenderer;
import com.company.report.errorcase.application.usecase.ActionListExportService;
import com.company.report.errorcase.domain.*;
import com.company.report.shared.ScopePath;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.dao.QueryTimeoutException;
import org.springframework.http.*;
import org.springframework.web.bind.annotation.*;
import java.util.Base64;
import java.util.EnumSet;
import java.util.Set;

@RestController
@RequestMapping("/action-list")
public class ActionListCsvController {
    private final ActionListExportService exports;
    private final ActionListExportLimits limits;
    private final ObjectMapper json;

    public ActionListCsvController(ActionListExportService exports, ActionListExportLimits limits, ObjectMapper json) {
        this.exports = exports;
        this.limits = limits;
        this.json = json;
    }

    @GetMapping("/export.csv")
    public ResponseEntity<byte[]> export(
            @RequestParam(name="scope_path", required=false) String scope,
            @RequestParam(name="status", required=false) String statuses,
            @RequestParam(name="severity", required=false) ErrorSeverity severity,
            @RequestParam(name="assignee", required=false) String assignee,
            @RequestParam(name="component", required=false) String component,
            @RequestParam(name="sort", defaultValue="LAST_SEEN_DESC") ActionListSort sort,
            HttpServletRequest http) throws JsonProcessingException {
        long caller = ReportCallerFilter.requireCaller(http);
        if (scope == null || !scope.matches("[a-z0-9_]{1,64}(\\.[a-z0-9_]{1,64}){0,7}"))
            throw new IllegalArgumentException("scope_path is required and must be a lowercase ltree path with at most 8 levels");
        long started = System.nanoTime();
        var batch = exports.export(caller, ScopePath.parse(scope), new ActionListFilters(statuses(statuses), severity, assignee, component, sort));
        byte[] csv = ActionListCsvRenderer.render(batch.rows(), limits.maxBytes());
        String manifest = Base64.getUrlEncoder().withoutPadding().encodeToString(json.writeValueAsBytes(manifest(batch)));
        if (System.nanoTime() - started > limits.timeout().toNanos()) throw new QueryTimeoutException("CSV export timed out");
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType("text/csv;charset=UTF-8"))
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"action-list.csv\"")
                .header(HttpHeaders.CACHE_CONTROL, "no-store")
                .header("X-Content-Type-Options", "nosniff")
                .header("X-Export-Manifest", manifest)
                .body(csv);
    }

    private ObjectNode manifest(ActionListExport batch) {
        var node = json.createObjectNode();
        node.put("schema_version", 1).put("scope_path", batch.query().scope().path().toString());
        node.put("include_descendants", batch.query().scope().includeDescendants()).put("row_count", batch.rows().size());
        node.put("read_transaction_started_at", batch.readTransactionStartedAt().toString());
        node.putNull("data_as_of").putNull("dataset_version");
        var filters = node.putObject("filters");
        batch.query().statuses().stream().map(Enum::name).sorted().forEach(filters.putArray("status")::add);
        filters.put("severity", batch.query().severity() == null ? null : batch.query().severity().name());
        filters.put("assignee", batch.query().assignee()).put("component", batch.query().component());
        filters.put("sort", batch.query().sort().name());
        return node;
    }

    private static Set<ErrorCaseStatus> statuses(String raw) {
        if (raw == null) return null;
        var result = EnumSet.noneOf(ErrorCaseStatus.class);
        try {
            for (String value : raw.split(",", -1)) result.add(ErrorCaseStatus.valueOf(value.trim()));
        } catch (IllegalArgumentException ex) {
            throw new IllegalArgumentException("invalid status filter");
        }
        return result;
    }
}
