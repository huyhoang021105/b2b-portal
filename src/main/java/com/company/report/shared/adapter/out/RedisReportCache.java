package com.company.report.shared.adapter.out;

import com.company.report.shared.application.port.ReportCache;
import io.micrometer.core.instrument.MeterRegistry;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.redis.core.Cursor;
import org.springframework.data.redis.core.ScanOptions;
import org.springframework.data.redis.core.StringRedisTemplate;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Supplier;

/**
 * {@link ReportCache} on Redis under {@code report:<job>:<key>}. Every failure (timeout, connection refused) is
 * a miss, and Redis is then left alone for {@code pause} so a dead Redis costs one timeout, not one per request.
 * Counter {@code report.cache{result=hit|miss|error|skipped}} feeds the benchmark's hit ratio.
 */
public class RedisReportCache implements ReportCache {

    private static final Logger log = LoggerFactory.getLogger(RedisReportCache.class);
    private static final String PREFIX = "report:";
    private static final int EVICT_BATCH = 500;

    private final StringRedisTemplate redis;
    private final Duration ttl;
    private final Duration pause;
    private final Clock clock;
    private final MeterRegistry meters;
    private volatile Instant pausedUntil = Instant.MIN;

    public RedisReportCache(StringRedisTemplate redis, Duration ttl, Duration pause, Clock clock, MeterRegistry meters) {
        this.redis = Objects.requireNonNull(redis, "redis must not be null");
        this.ttl = Objects.requireNonNull(ttl, "ttl must not be null");
        this.pause = Objects.requireNonNull(pause, "pause must not be null");
        this.clock = Objects.requireNonNull(clock, "clock must not be null");
        this.meters = Objects.requireNonNull(meters, "meters must not be null");
    }

    @Override
    public Optional<String> get(String jobName, String key) {
        Optional<String> value = call("get", () -> Optional.ofNullable(redis.opsForValue().get(PREFIX + jobName + ":" + key)))
                .flatMap(found -> found);
        if (value.isPresent()) {
            count("hit");
        } else if (!paused()) {
            count("miss");
        }
        return value;
    }

    @Override
    public void put(String jobName, String key, String value) {
        call("put", () -> {
            redis.opsForValue().set(PREFIX + jobName + ":" + key, value, ttl);
            return true;
        });
    }

    @Override
    public void evictJob(String jobName) {
        call("evict", () -> {
            ScanOptions match = ScanOptions.scanOptions().match(PREFIX + jobName + ":*").count(EVICT_BATCH).build();
            List<String> batch = new ArrayList<>();
            try (Cursor<String> keys = redis.scan(match)) {
                while (keys.hasNext()) {
                    batch.add(keys.next());
                    if (batch.size() == EVICT_BATCH) {
                        redis.delete(List.copyOf(batch));
                        batch.clear();
                    }
                }
            }
            if (!batch.isEmpty()) {
                redis.delete(batch);
            }
            return true;
        });
    }

    private <T> Optional<T> call(String operation, Supplier<T> work) {
        if (paused()) {
            count("skipped");
            return Optional.empty();
        }
        try {
            return Optional.of(work.get());
        } catch (RuntimeException e) {
            pausedUntil = clock.instant().plus(pause);
            count("error");
            log.warn("report cache unavailable operation={} pause={} reason={}", operation, pause, e.getClass().getSimpleName());
            return Optional.empty();
        }
    }

    private boolean paused() {
        return clock.instant().isBefore(pausedUntil);
    }

    private void count(String result) {
        meters.counter("report.cache", "result", result).increment();
    }
}
