package com.company.report.unit;

import com.company.report.shared.adapter.in.ReportPipelineScheduler;
import com.company.report.shared.adapter.in.ReportPipelineReplayController;
import com.company.report.shared.adapter.in.web.OperatorCredentialFilter;
import com.company.report.shared.adapter.out.ShedLockedReportPipeline;
import com.company.report.shared.application.PipelineBusyException;
import com.company.report.shared.application.OperationsUnavailableException;
import com.company.report.pipeline.application.DailyReportPipeline;
import com.company.report.fleet.application.port.*;
import com.company.report.identityreport.application.port.*;
import com.company.report.telemetry.application.port.*;
import com.company.report.shared.application.port.*;
import com.fasterxml.jackson.databind.ObjectMapper;
import net.javacrumbs.shedlock.core.*;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.*;
import java.time.*;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.mockito.ArgumentMatchers.*;

class ReportPipelineOperationsTest {
    private static final LocalDate DAY = LocalDate.of(2026,10,5);
    private final ReportPipeline delegate = mock(ReportPipeline.class);
    private final JobRunRecorder recorder = mock(JobRunRecorder.class);
    private final LockProvider provider = mock(LockProvider.class);
    private final JdbcTemplate jdbc = mock(JdbcTemplate.class);
    private final MutableClock clock = new MutableClock();
    private ShedLockedReportPipeline locked() {
        return new ShedLockedReportPipeline(provider,delegate,recorder,Duration.ofMinutes(10),Duration.ZERO);
    }
    @Test void busyLockDoesNotStartRunOrCallWriter() {
        when(provider.lock(any())).thenReturn(Optional.empty());
        assertThrows(PipelineBusyException.class, () -> locked().run(DAY,DAY));
        verifyNoInteractions(delegate,recorder);
    }
    @Test void writerFailureRecordsFailureAndAlwaysUnlocks() {
        SimpleLock lock = mock(SimpleLock.class);
        when(provider.lock(any())).thenReturn(Optional.of(lock));
        doThrow(new IllegalStateException("fixture failure")).when(delegate).run(DAY,DAY);
        assertThrows(IllegalStateException.class, () -> locked().run(DAY,DAY));
        verify(recorder).fail(any(),eq("pipeline execution failed"));
        verify(recorder,never()).succeed(any(),anyInt()); verify(lock).unlock();
    }
    @Test void invalidRangeDoesNotAcquireLease() {
        assertThrows(IllegalArgumentException.class, () -> locked().run(DAY,DAY.plusDays(30)));
        assertThrows(IllegalArgumentException.class, () -> locked().run(DAY.plusDays(1),DAY));
        verifyNoInteractions(provider);
    }
    @Test void busySchedulerRetriesYesterdayThenStopsAfterSuccess() {
        doThrow(new PipelineBusyException()).doNothing().when(delegate).run(DAY,DAY);
        var scheduler = new ReportPipelineScheduler(delegate,jdbc,clock,Duration.ofMinutes(30));
        scheduler.trigger(); scheduler.retry(); scheduler.retry();
        verify(delegate,times(2)).run(DAY,DAY);
    }
    @Test void schedulerStopsWhenPeerHasAlreadyCompletedDay() {
        when(jdbc.queryForObject(anyString(),eq(Boolean.class),eq(DAY))).thenReturn(false,true);
        doThrow(new PipelineBusyException()).when(delegate).run(DAY,DAY);
        var scheduler = new ReportPipelineScheduler(delegate,jdbc,clock,Duration.ofMinutes(30));
        scheduler.trigger(); scheduler.retry(); scheduler.retry();
        verify(delegate,times(1)).run(DAY,DAY);
    }
    @Test void failedSchedulerStopsAtRetryDeadline() {
        doThrow(new IllegalStateException("fixture failure")).when(delegate).run(DAY,DAY);
        var scheduler = new ReportPipelineScheduler(delegate,jdbc,clock,Duration.ofMinutes(30));
        scheduler.trigger(); clock.now = clock.now.plusSeconds(1801); scheduler.retry(); scheduler.retry();
        verify(delegate,times(1)).run(DAY,DAY);
    }
    @Test void emptyCredentialsFailClosedWhileReadRoutesRemainAccessible() throws Exception {
        var filter = new OperatorCredentialFilter("","",new ObjectMapper().findAndRegisterModules());
        var request = new MockHttpServletRequest("PATCH","/error-cases/fixture");
        request.addHeader("Authorization","Bearer any-value");
        var response = new MockHttpServletResponse(); var chain = new MockFilterChain();
        filter.doFilter(request,response,chain);
        assertEquals(401,response.getStatus()); assertNull(chain.getRequest());
        var read = new MockHttpServletRequest("GET","/reports/error-cases");
        chain = new MockFilterChain(); filter.doFilter(read,new MockHttpServletResponse(),chain);
        assertSame(read,chain.getRequest());
        assertThrows(IllegalArgumentException.class,() -> new OperatorCredentialFilter("same","same",new ObjectMapper()));
    }
    @Test void exhaustedBudgetStopsBeforeStartingAnotherJob() {
        var dim = mock(DimTenantRefreshUseCase.class); var vehicles = mock(BuildVehicleDailySnapshotUseCase.class);
        var fleet = mock(BuildFleetDailyRollupUseCase.class); var snapshots = mock(BuildTelemetryDailySnapshotUseCase.class);
        var telemetry = mock(BuildTelemetryDailyRollupUseCase.class); var org = mock(BuildOrgDailySnapshotUseCase.class);
        var users = mock(BuildUserDailySnapshotUseCase.class);
        var elapsed = new java.util.concurrent.atomic.AtomicLong();
        doAnswer(invocation -> { elapsed.set(Duration.ofMinutes(5).toNanos()); return null; }).when(dim).refresh(DAY);
        var pipeline = new DailyReportPipeline(dim,vehicles,fleet,snapshots,telemetry,org,users,
                Duration.ofMinutes(5),elapsed::get);
        assertThrows(OperationsUnavailableException.class,() -> pipeline.run(DAY,DAY));
        verifyNoInteractions(vehicles,fleet,snapshots,telemetry,org,users);
    }
    @Test void schedulerBeanDoesNotEnableReplayWhenItsOwnFlagIsOff() {
        var beans = new org.springframework.beans.factory.support.StaticListableBeanFactory(Map.of("pipeline",delegate));
        var controller = new ReportPipelineReplayController(beans.getBeanProvider(ReportPipeline.class),false);
        var request = new MockHttpServletRequest(); request.setAttribute(OperatorCredentialFilter.ACTOR,"backfill-operator");
        assertThrows(OperationsUnavailableException.class,() -> controller.replay(new ReportPipelineReplayController.Range(DAY,DAY),request));
        verifyNoInteractions(delegate);
    }
    private static final class MutableClock extends Clock {
        private Instant now = Instant.parse("2026-10-05T19:00:00Z");
        public ZoneId getZone() { return ZoneId.of("Asia/Ho_Chi_Minh"); }
        public Clock withZone(ZoneId zone) { return Clock.fixed(now,zone); }
        public Instant instant() { return now; }
    }
}
