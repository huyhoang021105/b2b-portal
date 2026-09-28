package com.company.report.bootstrap;

import com.company.report.errorcase.adapter.out.InMemoryErrorCaseRepositoryAdapter;
import com.company.report.errorcase.application.port.ErrorCaseRepositoryPort;
import com.company.report.errorcase.application.usecase.ErrorCaseService;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Spring @Configuration class responsible for wiring domain/application ports with infrastructure adapters.
 * In Clean / Hexagonal Architecture, core domain logic is decoupled from frameworks,
 * and dependency injection is configured here at the bootstrap boundary.
 */
@Configuration
public class BeanConfiguration {

    // --- Error Case Context (J2) ---
    @Bean
    public ErrorCaseRepositoryPort errorCaseRepositoryPort() {
        return new InMemoryErrorCaseRepositoryAdapter();
    }

    @Bean
    public ErrorCaseService errorCaseService(ErrorCaseRepositoryPort errorCaseRepositoryPort) {
        return new ErrorCaseService(errorCaseRepositoryPort);
    }
    
    // --- Ingest Context (J2 Track Bản Tin) ---
    @Bean
    public IngestEventRepositoryPort ingestEventRepositoryPort(JdbcTemplate jdbcTemplate) {
        return new PostgresIngestEventRepositoryAdapter(jdbcTemplate);
    }

    @Bean
    public IngestEventService ingestEventService(IngestEventRepositoryPort ingestEventRepositoryPort) {
        return new IngestEventService(ingestEventRepositoryPort);
    }
}


