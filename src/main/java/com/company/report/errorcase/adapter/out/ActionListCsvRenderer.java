package com.company.report.errorcase.adapter.out;

import com.company.report.errorcase.domain.ErrorCase;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.regex.Pattern;

public final class ActionListCsvRenderer {
    private ActionListCsvRenderer() {}
    public static final int MAX_ROWS = 10_000;
    public static final int DEFAULT_MAX_BYTES = 8_388_608;
    private static final String HEADER = "id,fingerprint,source,component,error_code,severity,status,occurrence_count,first_seen_at,last_seen_at,tenant_path,assignee_user_id,resolution_note,due_at,resolved_at,resolved_by\r\n";
    private static final Pattern RISK = Pattern.compile("[\\s\\p{Z}\\uFEFF]*[=+\\-@＝＋－＠].*|[\\t\\r\\n].*",Pattern.DOTALL);

    public static byte[] render(List<ErrorCase> rows) {
        return render(rows, DEFAULT_MAX_BYTES);
    }

    public static byte[] render(List<ErrorCase> rows, int maxBytes) {
        if (rows.size() > MAX_ROWS) throw new IllegalArgumentException("CSV row limit exceeded");
        if (maxBytes < 1) throw new IllegalArgumentException("CSV byte limit must be positive");
        var csv = new ByteArrayOutputStream();
        append(csv, HEADER, maxBytes);
        for (var row : rows) {
            var line = new StringBuilder();
            Object[] values = {row.getId(),row.getFingerprint(),row.getSource(),row.getComponent(),row.getErrorCode(),
                    row.getSeverity(),row.getStatus(),row.getOccurrenceCount(),row.getFirstSeenAt(),row.getLastSeenAt(),
                    row.getTenantPath(),row.getAssigneeUserId(),row.getResolutionNote(),row.getDueAt(),row.getResolvedAt(),row.getResolvedBy()};
            for (int i=0;i<values.length;i++) { if (i>0) line.append(','); line.append(cell(values[i])); }
            append(csv, line.append("\r\n").toString(), maxBytes);
        }
        return csv.toByteArray();
    }

    private static void append(ByteArrayOutputStream csv, String line, int maxBytes) {
        byte[] bytes = line.getBytes(StandardCharsets.UTF_8);
        if (bytes.length > maxBytes - csv.size())
            throw new IllegalArgumentException("CSV byte limit exceeded; narrow the filters");
        csv.writeBytes(bytes);
    }
    private static String cell(Object value) {
        String text = value == null ? "" : value.toString();
        if (RISK.matcher(text).matches()) text = "\t" + text;
        return "\"" + text.replace("\"","\"\"") + "\"";
    }
}
