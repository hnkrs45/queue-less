package com.queueless.configuration.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "counters")
public class Counter {

    @Id
    @Column(columnDefinition = "BINARY(16)")
    private UUID id;

    @Column(name = "service_id", nullable = false, columnDefinition = "BINARY(16)")
    private UUID serviceId;

    @Column(nullable = false, length = 80)
    private String name;

    @Column(name = "is_open", nullable = false)
    private boolean open;

    @Column(name = "current_operator_id", columnDefinition = "BINARY(16)")
    private UUID currentOperatorId;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected Counter() {}

    public Counter(UUID id, UUID serviceId, String name, boolean open, UUID currentOperatorId, Instant now) {
        this.id = id;
        this.serviceId = serviceId;
        this.name = name;
        this.open = open;
        this.currentOperatorId = currentOperatorId;
        this.createdAt = now;
        this.updatedAt = now;
    }

    public UUID getId() { return id; }
    public UUID getServiceId() { return serviceId; }
    public String getName() { return name; }
    public boolean isOpen() { return open; }
    public UUID getCurrentOperatorId() { return currentOperatorId; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getUpdatedAt() { return updatedAt; }

    public void setOpen(boolean open, Instant now) {
        this.open = open;
        this.updatedAt = now;
    }

    public void setCurrentOperatorId(UUID operatorId, Instant now) {
        this.currentOperatorId = operatorId;
        this.updatedAt = now;
    }
}
