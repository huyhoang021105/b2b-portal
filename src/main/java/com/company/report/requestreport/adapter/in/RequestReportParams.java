package com.company.report.requestreport.adapter.in;

import com.company.report.shared.adapter.in.dto.ReportParams;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.BindParam;
import java.time.Instant;

public record RequestReportParams(
        @NotNull @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant from,
        @NotNull @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant to,
        @NotBlank @Pattern(regexp = ReportParams.SCOPE_PATH_REGEX, message = ReportParams.SCOPE_PATH_MESSAGE)
        @BindParam("scope_path") String scopePath,
        String component, String route) {
}
