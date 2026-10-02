package com.company.report.unit;

import com.company.report.shared.application.JobExecution;
import com.company.report.shared.application.port.JobRunRecorder;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class JobExecutionTest {

    private static final LocalDate DAY = LocalDate.of(2026, 9, 10);
    private static final UUID RUN_ID = UUID.fromString("00000000-0000-0000-0000-000000000006");

    @Test
    @DisplayName("recording FAILED also fails: the job's own error is thrown, the recorder's is suppressed")
    void recorderFailureDoesNotHideJobFailure() {
        JobRunRecorder recorder = mock(JobRunRecorder.class);
        when(recorder.start("some_job", DAY)).thenReturn(RUN_ID);
        IllegalStateException recorderError = new IllegalStateException("connection lost");
        doThrow(recorderError).when(recorder).fail(any(), anyString());
        IllegalArgumentException jobError = new IllegalArgumentException("bad input row");

        IllegalArgumentException thrown = assertThrows(IllegalArgumentException.class,
                () -> JobExecution.run(recorder, "some_job", DAY, runId -> {
                    throw jobError;
                }));

        assertSame(jobError, thrown);
        assertEquals(1, thrown.getSuppressed().length);
        assertSame(recorderError, thrown.getSuppressed()[0]);
    }
}
