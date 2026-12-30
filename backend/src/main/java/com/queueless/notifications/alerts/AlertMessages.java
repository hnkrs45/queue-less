package com.queueless.notifications.alerts;

import com.queueless.ticketing.service.TicketAlertEvent;

import java.time.ZoneId;
import java.time.format.DateTimeFormatter;

final class AlertMessages {

    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HH:mm");

    private AlertMessages() {}

    static String title(TicketAlertEvent e) {
        return e.ticketCode() + switch (e.kind()) {
            case NEAR_TURN -> ": almost your turn";
            case CALLED -> ": it is your turn";
            case MISSED -> ": you missed your turn";
            case DAY_ENDED -> ": the queue has closed for the day";
        };
    }

    static String body(TicketAlertEvent e, ZoneId zone) {
        return switch (e.kind()) {
            case NEAR_TURN -> "Two or fewer people are ahead of you at " + e.serviceName()
                    + ". Please head back to the desk now.";
            case CALLED -> "Go to " + e.counterName() + " for " + e.serviceName()
                    + ". Please arrive by " + TIME.format(e.arriveBy().atZone(zone)) + ".";
            case MISSED -> e.recallCount() == 0
                    ? "You were called to " + e.counterName() + " for " + e.serviceName()
                            + ". Speak to the desk: staff can put you back in the queue once today."
                    : "You were called to " + e.counterName() + " for " + e.serviceName()
                            + " a second time. You can take a new ticket while the queue is open.";
            case DAY_ENDED -> "Your ticket for " + e.serviceName()
                    + " was not reached and has been cancelled. Please join again on the next working day.";
        };
    }
}
