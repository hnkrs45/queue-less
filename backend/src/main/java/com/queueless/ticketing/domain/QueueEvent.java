package com.queueless.ticketing.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "queue_events")
public class QueueEvent {

    @Id
    @Column(columnDefinition = "BINARY(16)")
    private UUID id;

    @Column(name = "queue_id", nullable = false, columnDefinition = "BINARY(16)")
    private UUID queueId;

    @Column(nullable = false, length = 40)
    private String action;

    @Column(name = "actor_id", nullable = false, columnDefinition = "BINARY(16)")
    private UUID actorId;

    @Column(name = "occurred_at", nullable = false)
    private Instant occurredAt;

    @Column(length = 280)
    private String reason;

    protected QueueEvent() {}

    public QueueEvent(UUID id, UUID queueId, String action, UUID actorId, Instant occurredAt, String reason) {
        this.id = id;
        this.queueId = queueId;
        this.action = action;
        this.actorId = actorId;
        this.occurredAt = occurredAt;
        this.reason = reason;
    }

    public UUID getId() { return id; }
    public UUID getQueueId() { return queueId; }
    public String getAction() { return action; }
    public UUID getActorId() { return actorId; }
    public Instant getOccurredAt() { return occurredAt; }
    public String getReason() { return reason; }
}
