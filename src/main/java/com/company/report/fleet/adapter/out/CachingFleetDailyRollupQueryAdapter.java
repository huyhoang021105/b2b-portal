package com.company.report.fleet.adapter.out;

import com.company.report.access.domain.ScopeFilter;
import com.company.report.fleet.application.port.FleetDailyRollupQueryPort;
import com.company.report.fleet.domain.FleetDailyRollup;
import com.company.report.shared.ScopePath;
import com.company.report.shared.application.DatasetVersion;
import com.company.report.shared.application.JobNames;
import com.company.report.shared.application.port.DatasetVersionReader;
import com.company.report.shared.application.port.ReportCache;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.time.LocalDate;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Supplier;

/**
 * Caches the stored rollup in front of {@link FleetDailyRollupQueryPort} (fleet-overview, fleet-trend). Called
 * only after the access check, with the filter it produced; the key holds that filter and the dataset version
 * of fleet_daily_rollup for the days read, so a narrower caller never gets a wider entry and a committed
 * rebuild is a miss on the next request. The version is read before the rows: rows read during a rebuild are
 * stored under the version that is already being replaced. Failures (503) are thrown and never stored, and
 * nothing is read from or written to the cache while a rollup run is RUNNING.
 */
public class CachingFleetDailyRollupQueryAdapter implements FleetDailyRollupQueryPort {

    private static final Logger log = LoggerFactory.getLogger(CachingFleetDailyRollupQueryAdapter.class);
    private static final String JOB = JobNames.FLEET_DAILY_ROLLUP;
    private static final TypeReference<List<FleetDailyRollup>> ROWS = new TypeReference<>() {
    };

    private final FleetDailyRollupQueryPort db;
    private final ReportCache cache;
    private final DatasetVersionReader versions;
    private final ObjectMapper json;

    public CachingFleetDailyRollupQueryAdapter(FleetDailyRollupQueryPort db, ReportCache cache,
                                               DatasetVersionReader versions, ObjectMapper json) {
        this.db = Objects.requireNonNull(db, "db must not be null");
        this.cache = Objects.requireNonNull(cache, "cache must not be null");
        this.versions = Objects.requireNonNull(versions, "versions must not be null");
        this.json = Objects.requireNonNull(json, "json must not be null");
    }

    @Override
    public List<FleetDailyRollup> findByDate(LocalDate snapshotDate, ScopeFilter filter) {
        String mode = filter.includeDescendants() ? "subtree" : "self";
        DatasetVersion version = versions.current(JOB, snapshotDate, snapshotDate);
        String key = "day:" + version.token() + ":" + snapshotDate + ":" + mode + ":" + filter.path();
        return cached(version, key, () -> db.findByDate(snapshotDate, filter));
    }

    @Override
    public List<FleetDailyRollup> findTrend(ScopePath scope, LocalDate from, LocalDate to) {
        DatasetVersion version = versions.current(JOB, from, to);
        String key = "trend:" + version.token() + ":" + from + ":" + to + ":" + scope;
        return cached(version, key, () -> db.findTrend(scope, from, to));
    }

    private List<FleetDailyRollup> cached(DatasetVersion version, String key, Supplier<List<FleetDailyRollup>> query) {
        if (version.rebuilding()) {
            return query.get();
        }
        Optional<List<FleetDailyRollup>> hit = cache.get(JOB, key).flatMap(this::read);
        if (hit.isPresent()) {
            return hit.get();
        }
        List<FleetDailyRollup> rows = query.get();
        try {
            cache.put(JOB, key, json.writeValueAsString(rows));
        } catch (JsonProcessingException e) {
            log.warn("fleet rollup not cached reason={}", e.getClass().getSimpleName());
        }
        return rows;
    }

    private Optional<List<FleetDailyRollup>> read(String value) {
        try {
            return Optional.of(json.readValue(value, ROWS));
        } catch (JsonProcessingException e) {
            log.warn("unreadable cached fleet rollup ignored reason={}", e.getClass().getSimpleName());
            return Optional.empty();
        }
    }
}
