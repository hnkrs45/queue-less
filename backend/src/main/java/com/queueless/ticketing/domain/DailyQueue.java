package com.queueless.ticketing.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.UUID;

@Entity
@Table(name = "daily_queues")
public class DailyQueue {

    @Id
    @Column(columnDefinition = "BINARY(16)")
    private UUID id;

    @Column(name = "service_id", nullable = false, columnDefinition = "BINARY(16)")
    private UUID serviceId;

    @Column(name = "local_date", nullable = false)
    private LocalDate localDate;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private QueueStatus status;

    @Column(name = "pause_reason", length = 280)
    private String pauseReason;

    @Column(name = "next_number", nullable = false)
    private int nextNumber;

    @Column(nullable = false)
    private long revision;

    @Column(name = "opening_time", nullable = false)
    private LocalTime openingTime;

    @Column(name = "closing_time", nullable = false)
    private LocalTime closingTime;

    @Column(name = "daily_capacity", nullable = false)
    private int dailyCapacity;

    @Column(name = "grace_seconds", nullable = false)
    private int graceSeconds;

    @Column(name = "default_service_minutes", nullable = false)
    private int defaultServiceMinutes;

    @Column(name = "opened_at", nullable = false)
    private Instant openedAt;

    @Column(name = "finalized_at")
    private Instant finalizedAt;

    protected DailyQueue() {}

    public DailyQueue(
            UUID id,
            UUID serviceId,
            LocalDate localDate,
            LocalTime openingTime,
            LocalTime closingTime,
            int dailyCapacity,
            int graceSeconds,
            int defaultServiceMinutes,
            Instant openedAt) {
        this.id = id;
        this.serviceId = serviceId;
        this.localDate = localDate;
        this.status = QueueStatus.OPEN;
        this.nextNumber = 1;
        this.revision = 0;
        this.openingTime = openingTime;
        this.closingTime = closingTime;
        this.dailyCapacity = dailyCapacity;
        this.graceSeconds = graceSeconds;
        this.defaultServiceMinutes = defaultServiceMinutes;
        this.openedAt = openedAt;
    }

    public UUID getId() { return id; }
    public UUID getServiceId() { return serviceId; }
    public LocalDate getLocalDate() { return localDate; }
    public QueueStatus getStatus() { return status; }
    public String getPauseReason() { return pauseReason; }
    public int getNextNumber() { return nextNumber; }
    public long getRevision() { return revision; }
    public LocalTime getOpeningTime() { return openingTime; }
    public LocalTime getClosingTime() { return closingTime; }
    public int getDailyCapacity() { return dailyCapacity; }
    public int getGraceSeconds() { return graceSeconds; }
    public int getDefaultServiceMinutes() { return defaultServiceMinutes; }
    public Instant getOpenedAt() { return openedAt; }
    public Instant getFinalizedAt() { return finalizedAt; }

    public int allocateNextNumber() {
        int current = this.nextNumber;
        this.nextNumber = current + 1;
        return current;
    }

    public int issuedCount() {
        return this.nextNumber - 1;
    }

    public long bumpRevision() {
        this.revision += 1;
        return this.revision;
    }

    public void setStatus(QueueStatus status, String pauseReason) {
        this.status = status;
        this.pauseReason = status == QueueStatus.PAUSED ? pauseReason : null;
    }

    public void markFinalized(Instant now) {
        this.status = QueueStatus.FINALIZED;
        this.pauseReason = null;
        this.finalizedAt = now;
    }
}
