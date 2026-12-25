package com.queueless.ticketing.service;

import java.util.UUID;

/**
 * Domain event published inside a ticketing transaction and consumed ONLY
 * by {@code @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)}.
 */
public record QueueChangedEvent(
        UUID queueId,
        long revision,
        UUID ticketOwnerId,
        String ticketStatus) {}
