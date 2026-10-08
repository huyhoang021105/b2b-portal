package com.company.report.unit;

import com.company.report.alerting.domain.FreshnessCheck;
import com.company.report.alerting.domain.FreshnessPolicy;
import com.company.report.alerting.domain.JobFreshness;
import com.company.report.alerting.domain.JobFreshness.Status;
import com.company.report.alerting.domain.JobRunSummary;
import com.company.report.alerting.domain.Signal;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

/** Pipeline at 02:00 Asia/Ho_Chi_Minh, must have started by 02:30, data of D-1 due by 04:00. Today is 09/10. */
class FreshnessCheckTest {

    private static final ZoneId HCM = ZoneId.of("Asia/Ho_Chi_Minh");
    private static final FreshnessPolicy POLICY =
            new FreshnessPolicy(HCM, LocalTime.of(2, 0), Duration.ofMinutes(30), Duration.ofHours(2));
    private static final LocalDate TODAY = LocalDate.of(2026, 10, 9);
    private static final LocalDate YESTERDAY = TODAY.minusDays(1);
    private static final LocalDate TWO_DAYS_AGO = TODAY.minusDays(2);

    @Test
    @DisplayName("D-1 built after the SLA: OK, every rule quiet, data age counted from the end of D-1")
    void builtInTime() {
        JobFreshness f = check(at("05:00"), YESTERDAY, YESTERDAY, 0);

        assertEquals(Status.OK, f.status());
        assertEquals(YESTERDAY, f.expectedDate());
        assertEquals(5L, f.dataAgeHours());
        assertSignals(f, Signal.OK, Signal.OK, Signal.OK);
    }

    @Test
    @DisplayName("SLA boundary: at 03:59 D-2 is still enough, at 04:00 D-1 is due and the data is late")
    void slaBoundary() {
        assertEquals(Status.OK, check(at("03:59"), TWO_DAYS_AGO, YESTERDAY, 0).status());

        JobFreshness late = check(at("04:00"), TWO_DAYS_AGO, YESTERDAY, 0);
        assertEquals(Status.LATE, late.status());
        assertSignals(late, Signal.BREACH, Signal.OK, Signal.OK);
    }

    @Test
    @DisplayName("start boundary: at 02:29 no run for D-1 yet is fine, at 02:30 the job did not run (F3, not F1)")
    void startBoundary() {
        assertEquals(Status.OK, check(at("02:29"), TWO_DAYS_AGO, TWO_DAYS_AGO, 0).status());

        JobFreshness notRun = check(at("02:30"), TWO_DAYS_AGO, TWO_DAYS_AGO, 0);
        assertEquals(Status.NOT_RUN, notRun.status());
        assertSignals(notRun, Signal.OK, Signal.OK, Signal.ABSENT);

        JobFreshness stillNotRun = check(at("05:00"), TWO_DAYS_AGO, TWO_DAYS_AGO, 0);
        assertSignals(stillNotRun, Signal.ABSENT, Signal.OK, Signal.ABSENT);
    }

    @Test
    @DisplayName("two failed runs in a row: FAILING (F2); one failure is not enough")
    void failing() {
        JobFreshness f = check(at("05:00"), TWO_DAYS_AGO, YESTERDAY, 2);
        assertEquals(Status.FAILING, f.status());
        assertEquals(Signal.BREACH, f.failing());

        assertEquals(Signal.OK, check(at("05:00"), TWO_DAYS_AGO, YESTERDAY, 1).failing());
    }

    @Test
    @DisplayName("a job that never ran: NOT_RUN, no data age, F1 gives no judgement")
    void neverRan() {
        JobFreshness f = check(at("05:00"), null, null, 0);

        assertEquals(Status.NOT_RUN, f.status());
        assertNull(f.dataAgeHours());
        assertSignals(f, Signal.ABSENT, Signal.OK, Signal.ABSENT);
    }

    @Test
    @DisplayName("a start grace longer than the SLA is a configuration error")
    void invalidPolicy() {
        assertThrows(IllegalArgumentException.class,
                () -> new FreshnessPolicy(HCM, LocalTime.of(2, 0), Duration.ofHours(3), Duration.ofHours(2)));
    }

    private static JobFreshness check(Instant now, LocalDate lastSuccess, LocalDate lastRun, int failures) {
        Instant finished = lastSuccess == null ? null : lastSuccess.plusDays(1).atTime(2, 10).atZone(HCM).toInstant();
        return FreshnessCheck.check(POLICY,
                new JobRunSummary("report_write_pipeline", lastSuccess, finished, lastRun, failures), now);
    }

    private static Instant at(String localTime) {
        return TODAY.atTime(LocalTime.parse(localTime)).atZone(HCM).toInstant();
    }

    private static void assertSignals(JobFreshness f, Signal late, Signal failing, Signal notRun) {
        assertEquals(late, f.late(), "F1 late");
        assertEquals(failing, f.failing(), "F2 failing");
        assertEquals(notRun, f.notRun(), "F3 not run");
    }
}
