package com.queueless.configuration.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;
import java.time.LocalTime;
import java.util.UUID;

@Entity
@Table(name = "services")
public class QueueServiceEntity {

    @Id
    @Column(columnDefinition = "BINARY(16)")
    private UUID id;

    @Column(name = "department_id", nullable = false, columnDefinition = "BINARY(16)")
    private UUID departmentId;

    @Column(nullable = false, length = 160)
    private String name;

    @Column(nullable = false, length = 10)
    private String prefix;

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

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected QueueServiceEntity() {}

    public QueueServiceEntity(
            UUID id,
            UUID departmentId,
            String name,
            String prefix,
            LocalTime openingTime,
            LocalTime closingTime,
            int dailyCapacity,
            int graceSeconds,
            int defaultServiceMinutes,
            Instant now) {
        this.id = id;
        this.departmentId = departmentId;
        this.name = name;
        this.prefix = prefix;
        this.openingTime = openingTime;
        this.closingTime = closingTime;
        this.dailyCapacity = dailyCapacity;
        this.graceSeconds = graceSeconds;
        this.defaultServiceMinutes = defaultServiceMinutes;
        this.createdAt = now;
        this.updatedAt = now;
    }

    public UUID getId() { return id; }
    public UUID getDepartmentId() { return departmentId; }
    public String getName() { return name; }
    public String getPrefix() { return prefix; }
    public LocalTime getOpeningTime() { return openingTime; }
    public LocalTime getClosingTime() { return closingTime; }
    public int getDailyCapacity() { return dailyCapacity; }
    public int getGraceSeconds() { return graceSeconds; }
    public int getDefaultServiceMinutes() { return defaultServiceMinutes; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getUpdatedAt() { return updatedAt; }

    public void updateConfig(
            String name,
            LocalTime openingTime,
            LocalTime closingTime,
            int dailyCapacity,
            int graceSeconds,
            int defaultServiceMinutes,
            Instant now) {
        this.name = name;
        this.openingTime = openingTime;
        this.closingTime = closingTime;
        this.dailyCapacity = dailyCapacity;
        this.graceSeconds = graceSeconds;
        this.defaultServiceMinutes = defaultServiceMinutes;
        this.updatedAt = now;
    }
}
