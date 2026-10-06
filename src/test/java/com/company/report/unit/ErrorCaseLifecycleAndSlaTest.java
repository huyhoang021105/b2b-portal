package com.company.report.unit;

import com.company.report.errorcase.domain.*;
import org.junit.jupiter.api.Test;
import java.time.*;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;

class ErrorCaseLifecycleAndSlaTest {
    private final BusinessCalendar vn = new BusinessCalendar(ZoneId.of("Asia/Ho_Chi_Minh"),
            EnumSet.range(DayOfWeek.MONDAY,DayOfWeek.FRIDAY), List.of(
                new BusinessCalendar.Window(LocalTime.of(9,0),LocalTime.of(12,0)),
                new BusinessCalendar.Window(LocalTime.of(13,0),LocalTime.of(17,0))),Set.of());
    private static Instant local(String value) { return OffsetDateTime.parse(value + "+07:00").toInstant(); }
    @Test void skipsLunchWeekendAndPreservesPartialHours() {
        assertEquals(local("2026-10-09T16:00:00"),vn.addHours(local("2026-10-09T11:00:00"),4));
        assertEquals(local("2026-10-12T13:30:00"),vn.addHours(local("2026-10-09T16:30:00"),4));
        assertEquals(local("2026-10-15T11:00:00"),vn.addHours(local("2026-10-09T16:00:00"),24));
        assertEquals(local("2026-10-26T10:00:00"),vn.addHours(local("2026-10-09T16:00:00"),72));
    }
    @Test void respectsHolidayAndTenantTimezoneAndConfiguredHours() {
        var holiday = new BusinessCalendar(vn.zone(),vn.workingDays(),vn.windows(),Set.of(LocalDate.of(2026,10,12)));
        assertEquals(local("2026-10-13T12:00:00"),holiday.addHours(local("2026-10-09T16:00:00"),4));
        var india = new BusinessCalendar(ZoneId.of("Asia/Kolkata"),vn.workingDays(),vn.windows(),Set.of());
        var sla = new ErrorCaseSla(Map.of(ErrorSeverity.P1,1,ErrorSeverity.P2,24,ErrorSeverity.P3,72),Map.of("vn",vn,"vn.india",india));
        assertEquals(Instant.parse("2026-10-06T04:30:00Z"),sla.dueAt("vn.india.sub",ErrorSeverity.P1,Instant.parse("2026-10-06T03:30:00Z")));
        assertEquals(local("2026-10-06T10:00:00"),sla.dueAt("vn.team",ErrorSeverity.P1,local("2026-10-06T09:00:00")));
        assertThrows(IllegalStateException.class,() -> sla.dueAt("vn_other",ErrorSeverity.P1,Instant.now()));
    }
    @Test void validatesEveryLifecycleTransition() {
        var allowed = Map.of(
            ErrorCaseStatus.NEW,Set.of(ErrorCaseStatus.ACKNOWLEDGED,ErrorCaseStatus.IN_PROGRESS,ErrorCaseStatus.RESOLVED,ErrorCaseStatus.WONT_FIX),
            ErrorCaseStatus.ACKNOWLEDGED,Set.of(ErrorCaseStatus.IN_PROGRESS,ErrorCaseStatus.RESOLVED,ErrorCaseStatus.WONT_FIX),
            ErrorCaseStatus.IN_PROGRESS,Set.of(ErrorCaseStatus.RESOLVED,ErrorCaseStatus.WONT_FIX),
            ErrorCaseStatus.REOPENED,Set.of(ErrorCaseStatus.ACKNOWLEDGED,ErrorCaseStatus.IN_PROGRESS,ErrorCaseStatus.RESOLVED,ErrorCaseStatus.WONT_FIX),
            ErrorCaseStatus.RESOLVED,Set.<ErrorCaseStatus>of(),ErrorCaseStatus.WONT_FIX,Set.<ErrorCaseStatus>of());
        for (var from : ErrorCaseStatus.values()) for (var to : ErrorCaseStatus.values())
            assertEquals(from == to || allowed.get(from).contains(to),from.canTransitionTo(to),from + " -> " + to);
    }
    @Test void occurrenceReopensWhileRetainingCountAndAssignment() {
        Instant now = Instant.now();
        ErrorCase c = new ErrorCase("id","fp","OUTBOX_EVENT","relay","failure",ErrorSeverity.P1,
                ErrorCaseStatus.RESOLVED,500,now.minusSeconds(60),now,"vn","oncall","fixed",now.plusSeconds(60),now,"operator");
        ErrorCase reopened = c.withOccurrence(now.plusSeconds(1));
        assertEquals(ErrorCaseStatus.REOPENED,reopened.getStatus()); assertEquals(501,reopened.getOccurrenceCount());
        assertEquals(c.getFirstSeenAt(),reopened.getFirstSeenAt()); assertEquals("oncall",reopened.getAssigneeUserId());
        assertNull(reopened.getResolvedAt()); assertNull(reopened.getResolvedBy());
        assertThrows(CaseConflictException.class,() -> c.apply(new ErrorCaseChange(ErrorCaseStatus.REOPENED,false,null,false,null,UUID.randomUUID(),"operator","trace"),now));
    }
    @Test void rejectsInvalidCalendarsAndSla() {
        assertThrows(IllegalArgumentException.class,() -> new BusinessCalendar(vn.zone(),Set.of(),vn.windows(),Set.of()));
        assertThrows(IllegalArgumentException.class,() -> new BusinessCalendar.Window(LocalTime.NOON,LocalTime.of(9,0)));
        assertThrows(IllegalArgumentException.class,() -> new ErrorCaseSla(Map.of(),Map.of("vn",vn)));
    }
}
