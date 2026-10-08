package com.company.report.errorcase.adapter.out;

import com.company.report.errorcase.application.port.RequestHourlyRollupRepositoryPort;
import com.company.report.errorcase.domain.RequestHourlyRollup;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;

public class InMemoryRequestHourlyRollupRepositoryAdapter implements RequestHourlyRollupRepositoryPort {

    private final ConcurrentMap<String, RequestHourlyRollup> store = new ConcurrentHashMap<>();

    @Override
    public int executeHourlyRollup(Instant startHour, Instant endHour, UUID jobRunId) {
        return store.size();
    }

    public void save(RequestHourlyRollup rollup) {
        String key = rollup.bucketHour() + ":" + rollup.component() + ":" + rollup.routeTemplate() + ":" + rollup.errorCategory();
        store.put(key, rollup);
    }

    @Override
    public List<RequestHourlyRollup> findRollupsByHour(Instant bucketHour) {
        return store.values().stream()
                .filter(r -> r.bucketHour().equals(bucketHour))
                .toList();
    }
}
