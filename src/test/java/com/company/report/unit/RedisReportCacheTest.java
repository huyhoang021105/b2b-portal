package com.company.report.unit;

import com.company.report.shared.adapter.out.RedisReportCache;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.RedisConnectionFailureException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** Redis failures never reach the caller, and a failure stops calls to Redis for the pause window. */
class RedisReportCacheTest {

    private static final Duration TTL = Duration.ofMinutes(10);
    private static final Duration PAUSE = Duration.ofSeconds(5);

    @SuppressWarnings("unchecked")
    private final ValueOperations<String, String> values = mock(ValueOperations.class);
    private final StringRedisTemplate redis = mock(StringRedisTemplate.class);
    private static final Instant NOW = Instant.parse("2026-10-13T03:00:00Z");
    private final Clock clock = mock(Clock.class);
    private final SimpleMeterRegistry meters = new SimpleMeterRegistry();
    private final RedisReportCache cache = new RedisReportCache(redis, TTL, PAUSE, clock, meters);

    RedisReportCacheTest() {
        when(clock.instant()).thenReturn(NOW);
    }

    @Test
    @DisplayName("hit and miss go through Redis under report:<job>:<key>; put sets the TTL")
    void readsAndWritesUnderJobPrefix() {
        when(redis.opsForValue()).thenReturn(values);
        when(values.get("report:fleet_daily_rollup:k1")).thenReturn("[1]");

        assertEquals(Optional.of("[1]"), cache.get("fleet_daily_rollup", "k1"));
        assertEquals(Optional.empty(), cache.get("fleet_daily_rollup", "k2"));
        cache.put("fleet_daily_rollup", "k2", "[2]");

        verify(values).set("report:fleet_daily_rollup:k2", "[2]", TTL);
        assertEquals(1.0, meters.counter("report.cache", "result", "hit").count());
        assertEquals(1.0, meters.counter("report.cache", "result", "miss").count());
    }

    @Test
    @DisplayName("Redis down: get is a miss, put and evict do nothing, nothing is thrown")
    void failuresAreMisses() {
        when(redis.opsForValue()).thenThrow(new RedisConnectionFailureException("down"));
        when(redis.scan(any())).thenThrow(new RedisConnectionFailureException("down"));

        assertEquals(Optional.empty(), cache.get("fleet_daily_rollup", "k1"));
        assertDoesNotThrow(() -> cache.put("fleet_daily_rollup", "k1", "[1]"));
        assertDoesNotThrow(() -> cache.evictJob("fleet_daily_rollup"));
        assertEquals(1.0, meters.counter("report.cache", "result", "error").count());
    }

    @Test
    @DisplayName("after a failure Redis is skipped for the pause window, then tried again")
    void pausesAfterFailure() {
        when(redis.opsForValue()).thenThrow(new RedisConnectionFailureException("down"));
        cache.get("fleet_daily_rollup", "k1");
        reset(redis);

        when(clock.instant()).thenReturn(NOW.plus(PAUSE).minusMillis(1));
        assertEquals(Optional.empty(), cache.get("fleet_daily_rollup", "k1"));
        cache.put("fleet_daily_rollup", "k1", "[1]");
        verify(redis, never()).opsForValue();
        assertEquals(2.0, meters.counter("report.cache", "result", "skipped").count());

        when(redis.opsForValue()).thenReturn(values);
        when(values.get(anyString())).thenReturn("[1]");
        when(clock.instant()).thenReturn(NOW.plus(PAUSE));
        assertEquals(Optional.of("[1]"), cache.get("fleet_daily_rollup", "k1"));
        verify(redis, times(1)).opsForValue();
    }
}
