package com.queueless.ticketing.domain;

public enum TicketStatus {
    WAITING,
    CALLED,
    IN_SERVICE,
    COMPLETED,
    MISSED,
    CANCELLED;

    public boolean isActive() {
        return this == WAITING || this == CALLED || this == IN_SERVICE;
    }

    public boolean occupiesCounter() {
        return this == CALLED || this == IN_SERVICE;
    }
}
