package com.company.report.errorcase.adapter.out;

import com.company.report.errorcase.domain.ErrorCase;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.regex.Pattern;

public final class ActionListCsvRenderer {
    private ActionListCsvRenderer() {}
    public static final int MAX_ROWS = 10_000;
    private static final String HEADER = "id,fingerprint,source,component,error_code,severity,status,occurrence_count,first_seen_at,last_seen_at,tenant_path,assignee_user_id,resolution_note,due_at,resolved_at,resolved_by\r\n";
    private static final Pattern RISK = Pattern.compile("[\\s\\p{Z}\\uFEFF]*[=+\\-@＝＋－＠].*|[\\t\\r\\n].*",Pattern.DOTALL);

    public static byte[] render(List<ErrorCase> rows) {
        if (rows.size() > MAX_ROWS) throw new IllegalArgumentException("CSV row limit exceeded");
        var csv = new StringBuilder(HEADER);
        for (var row : rows) {
            Object[] values = {row.getId(),row.getFingerprint(),row.getSource(),row.getComponent(),row.getErrorCode(),
                    row.getSeverity(),row.getStatus(),row.getOccurrenceCount(),row.getFirstSeenAt(),row.getLastSeenAt(),
                    row.getTenantPath(),row.getAssigneeUserId(),row.getResolutionNote(),row.getDueAt(),row.getResolvedAt(),row.getResolvedBy()};
            for (int i=0;i<values.length;i++) { if (i>0) csv.append(','); csv.append(cell(values[i])); }
            csv.append("\r\n");
        }
        return csv.toString().getBytes(StandardCharsets.UTF_8);
    }
    private static String cell(Object value) {
        String text = value == null ? "" : value.toString();
        if (RISK.matcher(text).matches()) text = "\t" + text;
        return "\"" + text.replace("\"","\"\"") + "\"";
    }
}
