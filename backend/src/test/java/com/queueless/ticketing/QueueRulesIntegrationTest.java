package com.queueless.ticketing;

import com.queueless.common.error.ApiException;
import com.queueless.identity.domain.StaffRole;
import com.queueless.reporting.ReportingService;
import com.queueless.support.MySqlTestBase;
import com.queueless.ticketing.api.TicketingDtos.TicketResponse;
import com.queueless.ticketing.domain.QueueStatus;
import com.queueless.ticketing.domain.TicketStatus;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;

import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

class QueueRulesIntegrationTest extends MySqlTestBase {

    @Autowired private ReportingService reporting;

    private static void refused(int status, String code, Executable action) {
        ApiException ex = assertThrows(ApiException.class, action);
        assertEquals(code, ex.getCode());
        assertEquals(status, ex.getStatus().value());
    }

    @Test
    void onlyTheListedTransitionsAreAllowed() {
        UUID op = operator();
        ticketing.updateCounter(op, counter1, true, null);
        UUID queue = ticketing.openTodayQueue(adminId, serviceId).id();
        Map<TicketStatus, Set<String>> allowed = Map.of(
                TicketStatus.WAITING, Set.of("cancel"),
                TicketStatus.CALLED, Set.of("cancel", "start", "miss"),
                TicketStatus.IN_SERVICE, Set.of("complete"),
                TicketStatus.COMPLETED, Set.of("feedback"),
                TicketStatus.MISSED, Set.of("recall"),
                TicketStatus.CANCELLED, Set.of());

        for (TicketStatus status : TicketStatus.values()) {
            for (String action : Set.of("cancel", "start", "complete", "miss", "recall", "feedback")) {
                jdbc.update("UPDATE tickets SET status = 'CANCELLED'");
                UUID owner = visitor();
                UUID ticket = join(owner, queue).id();
                Timestamp past = Timestamp.from(clock.instant().minusSeconds(600));
                if (status != TicketStatus.WAITING) {
                    jdbc.update("UPDATE tickets SET status = ?, counter_id = ?, called_at = ?, started_at = ?, ended_at = ? WHERE id = ?",
                            status.name(), bytes(counter1), past, past, past, bytes(ticket));
                }
                Executable run = () -> {
                    switch (action) {
                        case "cancel" -> ticketing.cancelTicket(owner, ticket);
                        case "start" -> ticketing.startTicket(op, ticket);
                        case "complete" -> ticketing.completeTicket(op, ticket);
                        case "miss" -> ticketing.missTicket(op, ticket, "No response");
                        case "recall" -> ticketing.recallTicket(op, ticket);
                        default -> ticketing.submitFeedback(owner, ticket, 5, null);
                    }
                };
                if (allowed.get(status).contains(action)) {
                    org.junit.jupiter.api.Assertions.assertDoesNotThrow(run, status + " " + action);
                } else {
                    ApiException ex = assertThrows(ApiException.class, run, status + " " + action);
                    assertEquals(409, ex.getStatus().value(), status + " " + action);
                }
            }
        }
    }

    @Test
    void missNeedsTheFullGracePeriodAndRecallWorksOnceAtTheTail() {
        clock.set("2026-06-15T10:00:00");
        UUID op = operator();
        ticketing.updateCounter(op, counter1, true, null);
        UUID queue = ticketing.openTodayQueue(adminId, serviceId).id();
        UUID first = join(visitor(), queue).id();
        clock.advance(Duration.ofMinutes(1));
        UUID second = join(visitor(), queue).id();

        call(op, counter1);
        clock.advance(Duration.ofSeconds(179));
        refused(409, "MISS_TOO_EARLY", () -> ticketing.missTicket(op, first, "No response"));
        clock.advance(Duration.ofSeconds(1));
        ticketing.missTicket(op, first, "No response");

        TicketResponse recalled = ticketing.recallTicket(op, first);
        assertEquals("DOC-001", recalled.code());
        assertEquals(1L, recalled.peopleAhead());
        assertNull(recalled.counterId());
        assertEquals(second, call(op, counter1).body().id());
        ticketing.startTicket(op, second);
        ticketing.completeTicket(op, second);

        assertEquals(first, call(op, counter1).body().id());
        clock.advance(Duration.ofSeconds(180));
        ticketing.missTicket(op, first, "No response again");
        refused(409, "RECALL_LIMIT_REACHED", () -> ticketing.recallTicket(op, first));
    }

    @Test
    void dayTurnsAtMidnightInKolkata() {
        clock.set("2026-06-15T23:59:58");
        UUID op = operator();
        ticketing.updateCounter(op, counter1, true, null);
        var queue = ticketing.openTodayQueue(adminId, serviceId);
        assertEquals(LocalDate.of(2026, 6, 15), queue.localDate());
        UUID ticket = join(visitor(), queue.id()).id();
        UUID late = visitor();

        clock.set("2026-06-16T00:00:00");
        refused(409, "QUEUE_WRONG_DATE", () -> join(late, queue.id()));
        refused(409, "PREVIOUS_DAY_NOT_FINALIZED", () -> ticketing.openTodayQueue(adminId, serviceId));

        // Yesterday can still be drained and finalized, and only then does today open at 001.
        assertEquals(ticket, call(op, counter1).body().id());
        ticketing.startTicket(op, ticket);
        ticketing.changeQueueStatus(adminId, queue.id(), QueueStatus.CLOSED, null);
        refused(409, "ACTIVE_TICKETS_REMAIN", () -> ticketing.finalizeQueue(adminId, queue.id()));
        ticketing.completeTicket(op, ticket);
        ticketing.finalizeQueue(adminId, queue.id());

        var today = ticketing.openTodayQueue(adminId, serviceId);
        assertEquals(LocalDate.of(2026, 6, 16), today.localDate());
        assertEquals("DOC-001", join(late, today.id()).code());
    }

    @Test
    void openingHoursAreStoredAsWrittenAndLimitJoins() {
        clock.set("2026-06-15T08:59:59");
        UUID created = UUID.randomUUID();
        UUID svc = service(deptId, "09:00:00", "17:00:00");
        UUID queue = ticketing.openTodayQueue(adminId, svc).id();
        assertEquals("09:00:00", jdbc.queryForObject(
                "SELECT CAST(opening_time AS CHAR) FROM daily_queues WHERE id = ?", String.class, bytes(queue)));
        UUID visitor = visitor();
        refused(409, "OUTSIDE_OPERATING_HOURS", () -> join(visitor, queue));
        clock.set("2026-06-15T09:00:00");
        join(visitor, queue);
        clock.set("2026-06-15T17:00:00");
        refused(409, "OUTSIDE_OPERATING_HOURS", () -> join(created, queue));
    }

    @Test
    void queueStatusControlsEachAction() {
        UUID op = operator();
        ticketing.updateCounter(op, counter1, true, null);
        UUID queue = ticketing.openTodayQueue(adminId, serviceId).id();
        join(visitor(), queue);
        UUID late = visitor();

        refused(400, "PAUSE_REASON_REQUIRED", () -> ticketing.changeQueueStatus(adminId, queue, QueueStatus.PAUSED, " "));
        ticketing.changeQueueStatus(adminId, queue, QueueStatus.PAUSED, "Printer jam");
        refused(409, "QUEUE_NOT_OPEN", () -> join(late, queue));
        refused(409, "QUEUE_CANNOT_CALL_NEXT", () -> call(op, counter1));

        ticketing.changeQueueStatus(adminId, queue, QueueStatus.CLOSED, null);
        refused(409, "QUEUE_NOT_OPEN", () -> join(late, queue));
        assertEquals(200, call(op, counter1).httpStatus());
    }

    @Test
    void operatorsStayInsideTheirDepartmentAndCounter() {
        UUID op = operator();
        UUID other = operator();
        UUID otherDept = identity.createDepartment(adminId, orgId, "Library").id();
        UUID foreignCounter = counter(service(otherDept, "00:00:00", "23:59:59"), "Desk");
        UUID queue = ticketing.openTodayQueue(adminId, serviceId).id();
        UUID visitor = visitor();
        UUID ticket = join(visitor, queue).id();

        refused(403, "FORBIDDEN", () -> ticketing.updateCounter(visitor, counter1, true, null));
        refused(403, "FORBIDDEN", () -> ticketing.updateCounter(op, foreignCounter, true, null));
        refused(403, "FORBIDDEN", () -> ticketing.getCounterDesk(op, foreignCounter));
        refused(403, "FORBIDDEN", () -> ticketing.openTodayQueue(op, serviceId));

        ticketing.updateCounter(op, counter1, true, null);
        refused(409, "OPERATOR_ALREADY_HAS_OPEN_COUNTER", () -> ticketing.updateCounter(op, counter2, true, null));
        call(op, counter1);
        refused(403, "COUNTER_NOT_HELD", () -> ticketing.startTicket(other, ticket));

        // An absent operator does not block the counter, and a removed one loses access at once.
        ticketing.updateCounter(adminId, counter1, null, other);
        ticketing.startTicket(other, ticket);
        UUID assignment = identity.getAssignmentsForUser(other).getFirst().id();
        identity.removeAssignment(adminId, assignment);
        refused(403, "FORBIDDEN", () -> ticketing.completeTicket(other, ticket));
        refused(409, "ASSIGNMENT_EXISTS", () -> identity.assignStaff(adminId, op, orgId, deptId, StaffRole.OPERATOR));
    }

    @Test
    void databaseItselfRefusesTwoActiveTicketsOnOneCounterAndASecondRating() {
        UUID op = operator();
        ticketing.updateCounter(op, counter1, true, null);
        UUID queue = ticketing.openTodayQueue(adminId, serviceId).id();
        UUID owner = visitor();
        UUID first = join(owner, queue).id();
        UUID second = join(visitor(), queue).id();
        call(op, counter1);
        assertThrows(DataIntegrityViolationException.class, () -> jdbc.update(
                "UPDATE tickets SET status = 'CALLED', counter_id = ? WHERE id = ?", bytes(counter1), bytes(second)));

        ticketing.startTicket(op, first);
        ticketing.completeTicket(op, first);
        refused(400, "INVALID_RATING", () -> ticketing.submitFeedback(owner, first, 6, null));
        ticketing.submitFeedback(owner, first, 4, null);
        refused(409, "FEEDBACK_ALREADY_SUBMITTED", () -> ticketing.submitFeedback(owner, first, 5, null));
        assertThrows(DataIntegrityViolationException.class, () -> jdbc.update(
                "INSERT INTO feedback (id, ticket_id, owner_id, rating, created_at) VALUES (?, ?, ?, 3, UTC_TIMESTAMP(6))",
                bytes(UUID.randomUUID()), bytes(first), bytes(owner)));
    }

    /**
     * Worked out by hand before running:
     *   A joins 10:00, called 10:10 at Counter 1, 10:12-10:20            wait 12, service 8
     *   B joins 10:05, missed at Counter 2, recalled 10:30, 11:10-11:20  wait 40 (from the recall), service 10
     *   C joins 10:10, 10:25-10:31 at Counter 1                          wait 15, service 6
     *   D joins 11:00, called at Counter 1, missed for good
     *   E joins 11:05, cancels
     * Mean wait 67/3 = 22.33, mean service 24/3 = 8.00, abandonment 2/5 = 0.4.
     */
    @Test
    void reportMatchesTheHandCalculatedDay() {
        UUID op1 = operator(), op2 = operator();
        clock.set("2026-06-15T09:30:00");
        ticketing.updateCounter(op1, counter1, true, null);
        ticketing.updateCounter(op2, counter2, true, null);
        UUID queue = ticketing.openTodayQueue(adminId, serviceId).id();
        UUID eOwner = visitor();

        clock.set("2026-06-15T10:00:00"); UUID a = join(visitor(), queue).id();
        clock.set("2026-06-15T10:05:00"); UUID b = join(visitor(), queue).id();
        clock.set("2026-06-15T10:10:00"); UUID c = join(visitor(), queue).id(); call(op1, counter1);
        clock.set("2026-06-15T10:12:00"); ticketing.startTicket(op1, a);
        clock.set("2026-06-15T10:20:00"); ticketing.completeTicket(op1, a); call(op2, counter2);
        clock.set("2026-06-15T10:24:00"); ticketing.missTicket(op2, b, "No response");
        clock.set("2026-06-15T10:25:00"); call(op1, counter1); ticketing.startTicket(op1, c);
        clock.set("2026-06-15T10:30:00"); ticketing.recallTicket(op2, b);
        clock.set("2026-06-15T10:31:00"); ticketing.completeTicket(op1, c);
        clock.set("2026-06-15T11:00:00"); UUID d = join(visitor(), queue).id();
        clock.set("2026-06-15T11:05:00"); UUID e = join(eOwner, queue).id();
        clock.set("2026-06-15T11:06:00"); ticketing.cancelTicket(eOwner, e);
        clock.set("2026-06-15T11:10:00"); call(op2, counter2); ticketing.startTicket(op2, b);
        clock.set("2026-06-15T11:15:00"); call(op1, counter1);
        clock.set("2026-06-15T11:18:00"); ticketing.missTicket(op1, d, "No response");
        clock.set("2026-06-15T11:20:00"); ticketing.completeTicket(op2, b);

        LocalDate day = LocalDate.of(2026, 6, 15);
        var all = reporting.generateReport(adminId, serviceId, day, day, null);
        assertEquals(5, all.issuedTickets());
        assertEquals(3, all.completedTickets());
        assertEquals(1, all.finalMissedTickets());
        assertEquals(1, all.cancelledTickets());
        assertEquals(new BigDecimal("22.33"), all.meanWaitMinutes());
        assertEquals(new BigDecimal("8.00"), all.meanServiceMinutes());
        assertEquals(0, all.dayEndAbandonmentRate().compareTo(new BigDecimal("0.4")));
        assertEquals(new LinkedHashMap<>(Map.of("Counter 1", 2L, "Counter 2", 1L)), all.completedByCounter());
        assertEquals(Map.of(10, 3L, 11, 2L), all.joinsByLocalHour());

        var second = reporting.generateReport(adminId, serviceId, day, day, counter2);
        assertEquals(1, second.completedTickets());
        assertEquals(new BigDecimal("40.00"), second.meanWaitMinutes());
        assertEquals(0, reporting.generateReport(adminId, serviceId, day.minusDays(1), day.minusDays(1), null).issuedTickets());
        refused(400, "INVALID_DATE_RANGE", () -> reporting.generateReport(adminId, serviceId, day, day.minusDays(1), null));
        UUID stranger = visitor();
        refused(403, "FORBIDDEN", () -> reporting.generateReport(stranger, serviceId, day, day, null));
    }
}
