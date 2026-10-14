package com.company.report.requestreport.application;

import com.company.report.shared.application.DatasetVersion;
import java.time.Instant;
import java.util.List;

public record RequestReadResult<T>(List<T> rows, DatasetVersion version, Instant generatedAt) {}
