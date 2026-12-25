package com.queueless.ticketing.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "tickets")
public class Ticket {

    @Id
    @Column(columnDefinition = "BINARY(16)")
    private UUID id;

    @Column(name = "queue_id", nullable = false, columnDefinition = "BINARY(16)")
    private UUID queueId;

    @Column(name = "owner_id", nullable = false, columnDefinition = "BINARY(16)")
    private UUID ownerId;

    @Column(nullable = false)
    private int number;

    @Column(nullable = false, length = 24)
    private String code;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private TicketStatus status;

    @Column(name = "entered_at", nullable = false)
    private Instant enteredAt;

    @Column(name = "counter_id", columnDefinition = "BINARY(16)")
    private UUID counterId;

    @Column(name = "called_at")
    private Instant calledAt;

    @Column(name = "started_at")
    private Instant startedAt;

    @Column(name = "ended_at")
    private Instant endedAt;

    @Column(name = "recall_count", nullable = false)
    private int recallCount;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected Ticket() {}

    public Ticket(
            UUID id,
            UUID queueId,
            UUID ownerId,
            int number,
            String code,
            Instant now) {
        this.id = id;
        this.queueId = queueId;
        this.ownerId = ownerId;
        this.number = number;
        this.code = code;
        this.status = TicketStatus.WAITING;
        this.enteredAt = now;
        this.recallCount = 0;
        this.createdAt = now;
        this.updatedAt = now;
    }

    public UUID getId() { return id; }
    public UUID getQueueId() { return queueId; }
    public UUID getOwnerId() { return ownerId; }
    public int getNumber() { return number; }
    public String getCode() { return code; }
    public TicketStatus getStatus() { return status; }
    public Instant getEnteredAt() { return enteredAt; }
    public UUID getCounterId() { return counterId; }
    public Instant getCalledAt() { return calledAt; }
    public Instant getStartedAt() { return startedAt; }
    public Instant getEndedAt() { return endedAt; }
    public int getRecallCount() { return recallCount; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getUpdatedAt() { return updatedAt; }

    public void callTo(UUID counterId, Instant now) {
        this.status = TicketStatus.CALLED;
        this.counterId = counterId;
        this.calledAt = now;
        this.updatedAt = now;
    }

    public void startService(Instant now) {
        this.status = TicketStatus.IN_SERVICE;
        this.startedAt = now;
        this.updatedAt = now;
    }

    public void complete(Instant now) {
        this.status = TicketStatus.COMPLETED;
        this.endedAt = now;
        this.updatedAt = now;
    }

    public void markMissed(Instant now) {
        this.status = TicketStatus.MISSED;
        this.endedAt = now;
        this.updatedAt = now;
    }

    public void recall(Instant now) {
        this.status = TicketStatus.WAITING;
        this.enteredAt = now;
        this.recallCount += 1;
        this.counterId = null;
        this.calledAt = null;
        this.endedAt = null;
        this.updatedAt = now;
    }

    public void cancel(Instant now) {
        this.status = TicketStatus.CANCELLED;
        this.endedAt = now;
        this.updatedAt = now;
    }
}
