package com.company.report.unit;

import com.company.report.telemetry.adapter.out.PostgresTelemetrySnapshotRepositoryAdapter;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import javax.sql.DataSource;
import java.util.UUID;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;

class PostgresTelemetrySnapshotRepositoryAdapterTest {
    @Test void nullDateIsRejectedBeforeStartingTransaction() {
        var adapter = new PostgresTelemetrySnapshotRepositoryAdapter(new JdbcTemplate(mock(DataSource.class)));
        assertThrows(NullPointerException.class, () -> adapter.executeSnapshot(null, UUID.randomUUID()));
    }
}
