package com.company.report.integration;

import com.company.report.shared.adapter.out.RedisReportCache;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.connection.RedisStandaloneConfiguration;
import org.springframework.data.redis.connection.lettuce.LettuceClientConfiguration;
import org.springframework.data.redis.connection.lettuce.LettuceConnectionFactory;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.time.Clock;
import java.time.Duration;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** {@link RedisReportCache} on a real Redis, including Redis hanging (paused container) and coming back. */
@Testcontainers
class RedisReportCacheIntegrationTest {

    private static final Duration TIMEOUT = Duration.ofMillis(500);

    @Container
    static final GenericContainer<?> REDIS = new GenericContainer<>("redis:7-alpine")
            .withExposedPorts(6379)
            .withNetworkMode(System.getenv().getOrDefault("W4_TEST_NETWORK", "bridge"));

    private static LettuceConnectionFactory connections;
    private static StringRedisTemplate redis;

    @BeforeAll
    static void connect() {
        connections = new LettuceConnectionFactory(
                new RedisStandaloneConfiguration(REDIS.getHost(), REDIS.getMappedPort(6379)),
                LettuceClientConfiguration.builder().commandTimeout(TIMEOUT).build());
        connections.afterPropertiesSet();
        connections.start();
        redis = new StringRedisTemplate(connections);
    }

    @AfterAll
    static void close() {
        connections.destroy();
    }

    private static RedisReportCache cache(Duration pause) {
        return new RedisReportCache(redis, Duration.ofMinutes(10), pause, Clock.systemUTC(), new SimpleMeterRegistry());
    }

    @Test
    @DisplayName("put then get returns the value, stored with a TTL")
    void roundTripWithTtl() {
        RedisReportCache cache = cache(Duration.ofSeconds(5));

        cache.put("job_a", "2026-09-10|vn", "{\"x\":1}");

        assertEquals(Optional.of("{\"x\":1}"), cache.get("job_a", "2026-09-10|vn"));
        Long ttl = redis.getExpire("report:job_a:2026-09-10|vn");
        assertTrue(ttl != null && ttl > 0 && ttl <= 600, "TTL was " + ttl);
    }

    @Test
    @DisplayName("evicting a job drops all of its keys and none of another job's")
    void evictJobOnlyTouchesThatJob() {
        RedisReportCache cache = cache(Duration.ofSeconds(5));
        for (int i = 0; i < 30; i++) {
            cache.put("job_evicted", "k" + i, "v");
        }
        cache.put("job_kept", "k0", "v");

        cache.evictJob("job_evicted");

        for (int i = 0; i < 30; i++) {
            assertEquals(Optional.empty(), cache.get("job_evicted", "k" + i));
        }
        assertEquals(Optional.of("v"), cache.get("job_kept", "k0"));
    }

    @Test
    @DisplayName("Redis hanging: a miss within the timeout, no exception; after it is back the cache works again")
    void hangingRedisIsAMissThenRecovers() {
        RedisReportCache cache = cache(Duration.ZERO);
        cache.put("job_outage", "k", "v");
        var docker = REDIS.getDockerClient();

        docker.pauseContainerCmd(REDIS.getContainerId()).exec();
        long started = System.nanoTime();
        Optional<String> during;
        try {
            during = cache.get("job_outage", "k");
            cache.put("job_outage", "k2", "v2");
        } finally {
            docker.unpauseContainerCmd(REDIS.getContainerId()).exec();
        }
        Duration took = Duration.ofNanos(System.nanoTime() - started);

        assertEquals(Optional.empty(), during);
        assertTrue(took.compareTo(Duration.ofSeconds(3)) < 0, "fallback took " + took);
        assertEquals(Optional.of("v"), cache.get("job_outage", "k"), "same entry readable after recovery");
    }
}
