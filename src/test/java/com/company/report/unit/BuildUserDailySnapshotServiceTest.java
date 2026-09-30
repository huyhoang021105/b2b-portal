package com.company.report.unit;

import com.company.report.identityreport.application.port.UserDailySnapshotWriterPort;
import com.company.report.identityreport.application.usecase.BuildUserDailySnapshotService;
import com.company.report.shared.application.port.JobRunRecorder;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class BuildUserDailySnapshotServiceTest {

    private static final LocalDate DAY = LocalDate.of(2026, 9, 10);
    private static final UUID RUN_ID = UUID.fromString("00000000-0000-0000-0000-000000000005");

    private final UserDailySnapshotWriterPort writer = mock(UserDailySnapshotWriterPort.class);
    private final JobRunRecorder recorder = mock(JobRunRecorder.class);
    private final BuildUserDailySnapshotService service = new BuildUserDailySnapshotService(writer, recorder);

    @BeforeEach
    void startReturnsRunId() {
        when(recorder.start(BuildUserDailySnapshotService.JOB_NAME, DAY)).thenReturn(RUN_ID);
    }

    @Test
    @DisplayName("writes the day with the run id and records the row count")
    void writesDay() {
        when(writer.replaceDay(DAY, RUN_ID)).thenReturn(88);

        assertEquals(88, service.build(DAY));
        verify(recorder).succeed(RUN_ID, 88);
    }

    @Test
    @DisplayName("a failed write is recorded as FAILED with a short message and rethrown")
    void failedWriteIsRecorded() {
        when(writer.replaceDay(DAY, RUN_ID)).thenThrow(new IllegalStateException("db down\nDetail: row"));

        assertThrows(IllegalStateException.class, () -> service.build(DAY));

        verify(recorder).fail(RUN_ID, "IllegalStateException: db down");
        verify(recorder, never()).succeed(any(), anyInt());
    }
}
