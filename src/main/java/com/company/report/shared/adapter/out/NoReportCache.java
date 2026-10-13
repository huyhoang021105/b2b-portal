package com.company.report.shared.adapter.out;

import com.company.report.shared.application.port.ReportCache;

import java.util.Optional;

/** Cache switched off (benchmark config A, or no Redis): every read goes to PostgreSQL. */
public class NoReportCache implements ReportCache {

    @Override
    public Optional<String> get(String jobName, String key) {
        return Optional.empty();
    }

    @Override
    public void put(String jobName, String key, String value) {
    }

    @Override
    public void evictJob(String jobName) {
    }
}
