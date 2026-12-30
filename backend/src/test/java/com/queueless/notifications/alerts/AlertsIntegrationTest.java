package com.queueless.notifications.alerts;

import com.queueless.common.error.ApiException;
import com.queueless.support.MySqlTestBase;
import com.queueless.ticketing.domain.QueueStatus;
import com.queueless.ticketing.service.TicketAlertEvent;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Duration;
import java.util.List;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AlertsIntegrationTest extends MySqlTestBase {

    @Autowired private AlertService alerts;
    @Autowired private ApplicationEventPublisher events;
    @Autowired private PlatformTransactionManager transactions;

    private String lastCode() {
        Matcher m = Pattern.compile("code is (\\d{6})").matcher(EMAILS.getLast());
        assertTrue(m.find());
        return m.group(1);
    }

    private UUID visitorWithEmailAlerts() {
        UUID id = visitor();
        alerts.sendEmailCode(id);
        assertTrue(alerts.confirmEmailCode(id, lastCode()).emailEnabled());
        EMAILS.clear();
        return id;
    }

    private void waitForStatus(String status, int count) throws InterruptedException {
        long end = System.currentTimeMillis() + 8000;
        while (count(status) != count && System.currentTimeMillis() < end) {
            Thread.sleep(50);
        }
        assertEquals(count, count(status), "outbox rows with status " + status);
    }

    private int count(String status) {
        return jdbc.queryForObject("SELECT COUNT(*) FROM alert_outbox WHERE status = ?", Integer.class, status);
    }

    private static void refused(String code, org.junit.jupiter.api.function.Executable action) {
        assertEquals(code, assertThrows(ApiException.class, action).getCode());
    }

    @Test
    void emailStaysOffUntilTheInboxOwnerConfirms() throws Exception {
        UUID id = visitor();
        refused("EMAIL_NOT_VERIFIED", () -> alerts.setEmailEnabled(id, true));
        alerts.sendEmailCode(id);
        refused("CODE_COOLDOWN", () -> alerts.sendEmailCode(id));
        String code = lastCode();
        String wrong = code.equals("000000") ? "000001" : "000000";

        UUID queue = ticketing.openTodayQueue(adminId, serviceId).id();
        join(id, queue);
        assertEquals(0, jdbc.queryForObject("SELECT COUNT(*) FROM alert_outbox", Integer.class));

        for (int i = 0; i < 5; i++) {
            refused("CODE_WRONG", () -> alerts.confirmEmailCode(id, wrong));
        }
        refused("CODE_EXPIRED", () -> alerts.confirmEmailCode(id, code));
        assertFalse(alerts.getSettings(id).emailEnabled());
    }

    @Test
    void codesExpireAndAreLimitedPerDay() {
        clock.set("2026-06-15T10:00:00");
        UUID id = visitor();
        for (int i = 0; i < 5; i++) {
            alerts.sendEmailCode(id);
            clock.advance(Duration.ofMinutes(10));
        }
        refused("CODE_EXPIRED", () -> alerts.confirmEmailCode(id, lastCode()));
        refused("CODE_LIMIT", () -> alerts.sendEmailCode(id));
        clock.advance(Duration.ofDays(1));
        alerts.sendEmailCode(id);
        alerts.confirmEmailCode(id, lastCode());
    }

    @Test
    void visitorHearsOncePerStepOfTheVisit() throws Exception {
        clock.set("2026-06-15T10:00:00");
        UUID op = operator();
        ticketing.updateCounter(op, counter1, true, null);
        UUID queue = ticketing.openTodayQueue(adminId, serviceId).id();
        for (int i = 0; i < 3; i++) {
            join(visitor(), queue);
        }
        UUID owner = visitorWithEmailAlerts();
        UUID ticket = join(owner, queue).id();
        assertEquals(0, EMAILS.size(), "three people ahead is too early");

        for (int i = 0; i < 3; i++) { // the first call leaves two ahead; later ones must not repeat the alert
            UUID t = call(op, counter1).body().id();
            ticketing.startTicket(op, t);
            ticketing.completeTicket(op, t);
        }
        waitForStatus("SENT", 1);
        assertTrue(EMAILS.getFirst().contains("DOC-004: almost your turn"));

        call(op, counter1);
        waitForStatus("SENT", 2);
        assertTrue(EMAILS.get(1).contains("Go to Counter 1") && EMAILS.get(1).contains("arrive by 10:03"), EMAILS.get(1));
        assertTrue(EMAILS.get(1).contains("/tickets/" + ticket));

        clock.advance(Duration.ofMinutes(3));
        ticketing.missTicket(op, ticket, "No response");
        waitForStatus("SENT", 3);
        assertTrue(EMAILS.get(2).contains("you missed your turn"));

        ticketing.recallTicket(op, ticket); // a new entry into the queue alerts again
        waitForStatus("SENT", 4);
        ticketing.changeQueueStatus(adminId, queue, QueueStatus.CLOSED, null);
        ticketing.finalizeQueue(adminId, queue);
        waitForStatus("SENT", 5);
        assertTrue(EMAILS.get(4).contains("closed for the day"));
    }

    @Test
    void switchedOffMeansSilent() {
        UUID owner = visitorWithEmailAlerts();
        alerts.setEmailEnabled(owner, false);
        join(owner, ticketing.openTodayQueue(adminId, serviceId).id());
        assertEquals(0, jdbc.queryForObject("SELECT COUNT(*) FROM alert_outbox", Integer.class));
    }

    @Test
    void providerOutageIsRetriedAndRejectionIsNot() throws Exception {
        UUID owner = visitorWithEmailAlerts();
        UUID queue = ticketing.openTodayQueue(adminId, serviceId).id();
        EMAIL_STATUS.set(503);
        join(owner, queue);
        long end = System.currentTimeMillis() + 4000;
        while (EMAILS.isEmpty() && System.currentTimeMillis() < end) Thread.sleep(20);
        EMAIL_STATUS.set(201);
        waitForStatus("SENT", 1);
        assertEquals(2, EMAILS.size());

        EMAIL_STATUS.set(400);
        join(visitorConfirmedThenRejecting(), queue);
        waitForStatus("FAILED", 1);
    }

    private UUID visitorConfirmedThenRejecting() {
        EMAIL_STATUS.set(201);
        UUID id = visitorWithEmailAlerts();
        EMAIL_STATUS.set(400);
        return id;
    }

    @Test
    void rolledBackChangeLeavesNoAlert() {
        UUID owner = visitorWithEmailAlerts();
        UUID queue = ticketing.openTodayQueue(adminId, serviceId).id();
        UUID other = visitor();
        var ticket = join(other, queue);
        new TransactionTemplate(transactions).executeWithoutResult(tx -> {
            events.publishEvent(new TicketAlertEvent(TicketAlertEvent.Kind.NEAR_TURN, ticket.id(), owner,
                    ticket.enteredAt(), ticket.code(), "Service", null, null, 0));
            assertEquals(1, jdbc.queryForObject("SELECT COUNT(*) FROM alert_outbox", Integer.class));
            tx.setRollbackOnly();
        });
        assertEquals(0, jdbc.queryForObject("SELECT COUNT(*) FROM alert_outbox", Integer.class));
        assertEquals(List.of(), EMAILS);
    }
}
