package com.company.report.unit;

import com.company.report.bootstrap.ParquetExportRunner;
import com.company.report.dataexport.application.usecase.ParquetExportService;
import com.company.report.dataexport.domain.ExportDataset;
import com.company.report.dataexport.domain.ExportManifest;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.DefaultApplicationArguments;

import java.nio.file.Path;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class ParquetExportRunnerTest {

    private static final LocalDate DAY = LocalDate.of(2026, 9, 22);
    private final ParquetExportService service = mock(ParquetExportService.class);

    @Test
    @DisplayName("exports every listed dataset of the day and scope into the directory, in order")
    void exportsEachDataset() {
        when(service.export(any(), any(), any(), any())).thenReturn(new ExportManifest(
                ExportDataset.FLEET_DAILY_ROLLUP, DAY, "vn.xanh_ha_noi", 3, Instant.EPOCH, List.of(), "f", "sha"));
        new ParquetExportRunner(service, "2026-09-22", "vn.xanh_ha_noi",
                "fleet_daily_rollup, vehicle_daily_snapshot", "out").run(new DefaultApplicationArguments());

        var order = inOrder(service);
        order.verify(service).export("fleet_daily_rollup", DAY, "vn.xanh_ha_noi", Path.of("out"));
        order.verify(service).export("vehicle_daily_snapshot", DAY, "vn.xanh_ha_noi", Path.of("out"));
    }

    @Test
    @DisplayName("a malformed day is refused before anything is exported")
    void badDayIsRefused() {
        ParquetExportRunner runner = new ParquetExportRunner(service, "22/09/2026", "vn", "fleet_daily_rollup", "out");

        assertThrows(java.time.format.DateTimeParseException.class, () -> runner.run(new DefaultApplicationArguments()));
        verify(service, never()).export(any(), any(), any(), any());
    }
}
