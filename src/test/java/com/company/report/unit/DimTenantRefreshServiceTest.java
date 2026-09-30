package com.company.report.unit;

import com.company.report.identityreport.application.port.DimTenantRefreshPort;
import com.company.report.identityreport.application.usecase.DimTenantRefreshService;
import com.company.report.shared.application.port.JobRunRecorder;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.InOrder;

import java.time.LocalDate;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class DimTenantRefreshServiceTest {

    private static final LocalDate DAY = LocalDate.of(2026, 9, 22);
    private static final UUID RUN_ID = UUID.fromString("00000000-0000-0000-0000-000000000001");

    private final DimTenantRefreshPort port = mock(DimTenantRefreshPort.class);
    private final JobRunRecorder recorder = mock(JobRunRecorder.class);
    private final DimTenantRefreshService service = new DimTenantRefreshService(port, recorder);

    @Test
    @DisplayName("success: start RUNNING, refresh, then SUCCESS with the changed row count")
    void recordsSuccess() {
        when(recorder.start(DimTenantRefreshService.JOB_NAME, DAY)).thenReturn(RUN_ID);
        when(port.refreshFromSource()).thenReturn(3);

        int rows = service.refresh(DAY);

        assertEquals(3, rows);
        InOrder order = inOrder(recorder, port);
        order.verify(recorder).start("dim_tenant_refresh", DAY);
        order.verify(port).refreshFromSource();
        order.verify(recorder).succeed(RUN_ID, 3);
        verify(recorder, never()).fail(any(), anyString());
    }

    @Test
    @DisplayName("failure: marks the run FAILED with a short message and rethrows")
    void recordsFailure() {
        when(recorder.start(DimTenantRefreshService.JOB_NAME, DAY)).thenReturn(RUN_ID);
        IllegalStateException boom = new IllegalStateException("db down\nDetail: secret row");
        when(port.refreshFromSource()).thenThrow(boom);

        IllegalStateException thrown = assertThrows(IllegalStateException.class, () -> service.refresh(DAY));

        assertSame(boom, thrown);
        verify(recorder).fail(RUN_ID, "IllegalStateException: db down");
        verify(recorder, never()).succeed(any(), anyInt());
    }

    @Test
    @DisplayName("rejects a null run date before opening a run")
    void rejectsNullDate() {
        assertThrows(NullPointerException.class, () -> service.refresh(null));
        verify(recorder, never()).start(anyString(), any());
    }
}
