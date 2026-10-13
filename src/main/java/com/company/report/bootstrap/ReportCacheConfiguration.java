package com.company.report.bootstrap;

import com.company.report.shared.adapter.out.NoReportCache;
import com.company.report.shared.adapter.out.RedisReportCache;
import com.company.report.shared.application.port.DatasetChangeListener;
import com.company.report.shared.application.port.ReportCache;
import io.micrometer.core.instrument.MeterRegistry;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.redis.core.StringRedisTemplate;

import java.time.Clock;
import java.time.Duration;

/** Report cache: Redis when {@code reports.cache.enabled}, otherwise none. Each committed job run evicts its job. */
@Configuration
public class ReportCacheConfiguration {

    @Bean
    public ReportCache reportCache(@Value("${reports.cache.enabled:false}") boolean enabled,
                                   @Value("${reports.cache.ttl:PT10M}") Duration ttl,
                                   @Value("${reports.cache.pause-after-failure:PT5S}") Duration pause,
                                   ObjectProvider<StringRedisTemplate> redis, MeterRegistry meters) {
        StringRedisTemplate template = redis.getIfAvailable();
        if (!enabled || template == null) {
            return new NoReportCache();
        }
        return new RedisReportCache(template, ttl, pause, Clock.systemUTC(), meters);
    }

    @Bean
    public DatasetChangeListener reportCacheEviction(ReportCache reportCache) {
        return (jobName, day) -> reportCache.evictJob(jobName);
    }
}
