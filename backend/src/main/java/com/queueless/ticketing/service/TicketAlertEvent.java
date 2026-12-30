package com.queueless.ticketing.service;

import java.time.Instant;
import java.util.UUID;

/**
 * Something a visitor should hear about while away from the page. Published inside the queue
 * transaction, so the alert is stored if and only if the change itself commits.
 */
public record TicketAlertEvent(
        Kind kind,
        UUID ticketId,
        UUID ownerId,
        Instant enteredAt,
        String ticketCode,
        String serviceName,
        String counterName,
        Instant arriveBy,
        int recallCount) {

    public enum Kind { NEAR_TURN, CALLED, MISSED, DAY_ENDED }
}
