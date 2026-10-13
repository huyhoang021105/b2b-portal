package com.company.report.integration;

import com.company.report.access.adapter.in.AccessExceptionHandler;
import com.company.report.access.adapter.in.ReportCallerFilter;
import com.company.report.access.adapter.out.PostgresScopeGrantReader;
import com.company.report.access.application.usecase.ReportAccessService;
import com.company.report.access.domain.ScopeFilter;
import com.company.report.fleet.adapter.in.FleetOverviewController;
import com.company.report.fleet.adapter.in.FleetTrendController;
import com.company.report.fleet.adapter.out.CachingFleetDailyRollupQueryAdapter;
import com.company.report.fleet.adapter.out.PostgresFleetDailyRollupQueryAdapter;
import com.company.report.fleet.adapter.out.PostgresFleetDailyRollupWriterAdapter;
import com.company.report.fleet.adapter.out.PostgresVehicleSnapshotRepositoryAdapter;
import com.company.report.fleet.adapter.out.PostgresVehicleStateSourceAdapter;
import com.company.report.fleet.application.port.FleetDailyRollupQueryPort;
import com.company.report.fleet.application.usecase.BuildFleetDailyRollupService;
import com.company.report.fleet.application.usecase.BuildVehicleDailySnapshotService;
import com.company.report.fleet.application.usecase.FleetOverviewService;
import com.company.report.fleet.domain.FleetDailyRollup;
import com.company.report.shared.ScopePath;
import com.company.report.shared.adapter.in.GlobalExceptionHandler;
import com.company.report.shared.adapter.out.DatasetChangeNotifyingRecorder;
import com.company.report.shared.adapter.out.PostgresDatasetVersionReader;
import com.company.report.shared.adapter.out.PostgresJobRunHistoryAdapter;
import com.company.report.shared.adapter.out.PostgresJobRunRecorder;
import com.company.report.shared.adapter.out.PostgresReportMetaReader;
import com.company.report.shared.adapter.out.RedisReportCache;
import com.company.report.shared.application.JobNames;
import com.company.report.shared.application.ReportMetaService;
import com.company.report.shared.application.port.JobRunRecorder;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.connection.RedisStandaloneConfiguration;
import org.springframework.data.redis.connection.lettuce.LettuceClientConfiguration;
import org.springframework.data.redis.connection.lettuce.LettuceConnectionFactory;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.converter.json.MappingJackson2HttpMessageConverter;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.time.Clock;
import java.time.Duration;
import java.time.LocalDate;
import java.util.List;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;

import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.hasSize;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * fleet-overview and fleet-trend through the Redis cache, end to end on PostgreSQL and Redis: auth runs before
 * the cache, callers with different grants never share an entry, a committed rebuild is visible on the next
 * request, and a hanging Redis still answers 200 from PostgreSQL. Seeded grants as in FleetOverviewScope test.
 */
@Testcontainers
class FleetReportCacheIntegrationTest {

    private static final LocalDate DAY = LocalDate.of(2026, 8, 24);
    private static final String TOKENS = "sac:7005,self:7002,both:7004,global:7036";

    @Container
    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:15-alpine")
            .withDatabaseName("b2b_portal").withUsername("b2b_portal").withPassword("postgres")
            .withNetworkMode(System.getenv().getOrDefault("W4_TEST_NETWORK", "bridge"));

    @Container
    static final GenericContainer<?> REDIS = new GenericContainer<>("redis:7-alpine").withExposedPorts(6379)
            .withNetworkMode(System.getenv().getOrDefault("W4_TEST_NETWORK", "bridge"));

    private static final AtomicInteger DB_READS = new AtomicInteger();
    private static JdbcTemplate jdbc;
    private static LettuceConnectionFactory connections;
    private static StringRedisTemplate redis;
    private static JobRunRecorder recorder;
    private static MockMvc mvc;

    @BeforeAll
    static void build() throws Exception {
        jdbc = MockFleetEvents.migrate(POSTGRES);
        connections = new LettuceConnectionFactory(
                new RedisStandaloneConfiguration(REDIS.getHost(), REDIS.getMappedPort(6379)),
                // Generous for a loaded CI machine; the hanging-Redis case only needs it to be finite.
                LettuceClientConfiguration.builder().commandTimeout(Duration.ofSeconds(2)).build());
        connections.afterPropertiesSet();
        connections.start();
        redis = new StringRedisTemplate(connections);
        RedisReportCache cache = new RedisReportCache(redis, Duration.ofMinutes(10), Duration.ZERO,
                Clock.systemUTC(), new SimpleMeterRegistry());
        recorder = new DatasetChangeNotifyingRecorder(new PostgresJobRunRecorder(jdbc),
                (job, day) -> cache.evictJob(job), Set.of(JobNames.FLEET_DAILY_ROLLUP));

        PostgresJobRunHistoryAdapter history = new PostgresJobRunHistoryAdapter(jdbc);
        MockFleetEvents.loadEvents(jdbc);
        new BuildVehicleDailySnapshotService(new PostgresVehicleStateSourceAdapter(jdbc),
                new PostgresVehicleSnapshotRepositoryAdapter(jdbc), recorder, history).build(DAY);
        new BuildFleetDailyRollupService(new PostgresFleetDailyRollupWriterAdapter(jdbc), recorder, history).build(DAY);

        ObjectMapper json = new ObjectMapper().registerModule(new JavaTimeModule())
                .disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS);
        FleetDailyRollupQueryPort counted = counting(new PostgresFleetDailyRollupQueryAdapter(jdbc, 1));
        FleetOverviewService fleet = new FleetOverviewService(new CachingFleetDailyRollupQueryAdapter(counted, cache,
                new PostgresDatasetVersionReader(jdbc), json));
        ReportAccessService access = new ReportAccessService(new PostgresScopeGrantReader(jdbc), Clock.systemUTC());
        ReportMetaService meta = new ReportMetaService(new PostgresReportMetaReader(jdbc), Clock.systemUTC());
        mvc = MockMvcBuilders.standaloneSetup(new FleetOverviewController(fleet, access, meta),
                        new FleetTrendController(fleet, access, meta))
                .setControllerAdvice(new AccessExceptionHandler(), new GlobalExceptionHandler())
                .setMessageConverters(new MappingJackson2HttpMessageConverter(json))
                .addFilters(new ReportCallerFilter(TOKENS, json))
                .build();
    }

    @AfterAll
    static void close() {
        connections.destroy();
    }

    @BeforeEach
    void emptyCache() {
        redis.execute(connection -> {
            connection.serverCommands().flushAll();
            return null;
        }, true);
        DB_READS.set(0);
    }

    @Test
    @DisplayName("cold then warm: same body, the second request does not reach PostgreSQL")
    void warmRequestSkipsTheDatabase() throws Exception {
        String cold = mvc.perform(fleet("global", "vn")).andExpect(status().isOk())
                .andExpect(jsonPath("$.data", hasSize(7))).andReturn().getResponse().getContentAsString();
        String warm = mvc.perform(fleet("global", "vn")).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();

        assertEquals(1, DB_READS.get());
        assertEquals(cold.replaceAll("\"generated_at\":\"[^\"]+\"", ""),
                warm.replaceAll("\"generated_at\":\"[^\"]+\"", ""));
    }

    @Test
    @DisplayName("a GLOBAL caller warming vn never widens a narrower caller: own rows only, or 403")
    void grantsAreNeverShared() throws Exception {
        mvc.perform(fleet("global", "vn")).andExpect(jsonPath("$.data", hasSize(7)));
        mvc.perform(fleet("global", "vn.gsm_sai_gon.quan_1")).andExpect(status().isOk());

        mvc.perform(fleet("self", "vn.gsm_sai_gon.quan_1"))
                .andExpect(jsonPath("$.data[*].scope_path", contains("vn.gsm_sai_gon.quan_1")));
        mvc.perform(fleet("sac", "vn")).andExpect(status().isForbidden());
        mvc.perform(fleet("sac", "vn.xanh_ha_noi")).andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("a committed rebuild of the day shows on the next request, and its keys are evicted")
    void rebuildIsVisibleAtOnce() throws Exception {
        mvc.perform(fleet("global", "vn")).andExpect(jsonPath("$.data[0].removed_1d").isEmpty());
        jdbc.update("UPDATE rpt.fleet_daily_rollup SET removed_1d = 42 WHERE snapshot_date = ? AND scope_path = 'vn'",
                DAY);
        mvc.perform(fleet("global", "vn")).andExpect(jsonPath("$.data[0].removed_1d").isEmpty());

        recorder.succeed(recorder.start(JobNames.FLEET_DAILY_ROLLUP, DAY), 7);   // the rebuild commits

        assertTrue(redis.keys("report:" + JobNames.FLEET_DAILY_ROLLUP + ":*").isEmpty(), "evicted after commit");
        mvc.perform(fleet("global", "vn")).andExpect(jsonPath("$.data[0].removed_1d").value(42));
        jdbc.update("UPDATE rpt.fleet_daily_rollup SET removed_1d = NULL WHERE snapshot_date = ? AND scope_path = 'vn'",
                DAY);
        recorder.succeed(recorder.start(JobNames.FLEET_DAILY_ROLLUP, DAY), 7);
    }

    @Test
    @DisplayName("fleet-trend is cached too and follows a rebuild of a day inside its range")
    void trendIsCachedAndInvalidated() throws Exception {
        MockHttpServletRequestBuilder trend = get("/reports/fleet-trend").header("Authorization", "Bearer both")
                .param("from", "2026-08-20").param("to", DAY.toString()).param("scope_path", "vn.xanh_ha_noi");
        mvc.perform(trend).andExpect(jsonPath("$.data[0].removed_1d").isEmpty());
        mvc.perform(trend).andExpect(status().isOk());
        assertEquals(1, DB_READS.get());

        jdbc.update("UPDATE rpt.fleet_daily_rollup SET removed_1d = 7 WHERE snapshot_date = ? "
                + "AND scope_path = 'vn.xanh_ha_noi'", DAY);
        recorder.succeed(recorder.start(JobNames.FLEET_DAILY_ROLLUP, DAY), 7);

        mvc.perform(trend).andExpect(jsonPath("$.data[0].removed_1d").value(7));
        jdbc.update("UPDATE rpt.fleet_daily_rollup SET removed_1d = NULL WHERE snapshot_date = ? "
                + "AND scope_path = 'vn.xanh_ha_noi'", DAY);
        recorder.succeed(recorder.start(JobNames.FLEET_DAILY_ROLLUP, DAY), 7);
    }

    @Test
    @DisplayName("Redis hanging: 200 with the right rows from PostgreSQL; after it is back the cache is used again")
    void hangingRedisStillAnswers() throws Exception {
        var docker = REDIS.getDockerClient();
        docker.pauseContainerCmd(REDIS.getContainerId()).exec();
        try {
            mvc.perform(fleet("both", "vn.xanh_ha_noi")).andExpect(status().isOk())
                    .andExpect(jsonPath("$.data[*].scope_path",
                            contains("vn.xanh_ha_noi", "vn.xanh_ha_noi.cau_giay", "vn.xanh_ha_noi.long_bien")));
        } finally {
            docker.unpauseContainerCmd(REDIS.getContainerId()).exec();
        }

        // A write sent while paused may still land after unpause, so the first read after recovery may hit.
        mvc.perform(fleet("both", "vn.xanh_ha_noi")).andExpect(status().isOk());
        int afterRecovery = DB_READS.get();
        mvc.perform(fleet("both", "vn.xanh_ha_noi")).andExpect(status().isOk());
        assertTrue(afterRecovery <= 2, "reads: " + afterRecovery);
        assertEquals(afterRecovery, DB_READS.get(), "the cache serves again after recovery");
    }

    private static MockHttpServletRequestBuilder fleet(String token, String scope) {
        return get("/reports/fleet-overview").header("Authorization", "Bearer " + token)
                .param("date", DAY.toString()).param("scope_path", scope);
    }

    private static FleetDailyRollupQueryPort counting(FleetDailyRollupQueryPort db) {
        return new FleetDailyRollupQueryPort() {
            @Override
            public List<FleetDailyRollup> findByDate(LocalDate snapshotDate, ScopeFilter filter) {
                DB_READS.incrementAndGet();
                return db.findByDate(snapshotDate, filter);
            }

            @Override
            public List<FleetDailyRollup> findTrend(ScopePath scope, LocalDate from, LocalDate to) {
                DB_READS.incrementAndGet();
                return db.findTrend(scope, from, to);
            }
        };
    }
}
