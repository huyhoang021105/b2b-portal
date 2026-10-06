package com.company.report.shared.application.port;

import java.time.LocalDate;

public interface ReportPipeline {
    void run(LocalDate from, LocalDate to);
}
