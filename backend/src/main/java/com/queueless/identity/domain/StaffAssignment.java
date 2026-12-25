package com.queueless.identity.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "staff_assignments")
public class StaffAssignment {

    @Id
    @Column(columnDefinition = "BINARY(16)")
    private UUID id;

    @Column(name = "user_id", nullable = false, columnDefinition = "BINARY(16)")
    private UUID userId;

    @Column(name = "organization_id", nullable = false, columnDefinition = "BINARY(16)")
    private UUID organizationId;

    @Column(name = "department_id", columnDefinition = "BINARY(16)")
    private UUID departmentId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private StaffRole role;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    protected StaffAssignment() {}

    public StaffAssignment(UUID id, UUID userId, UUID organizationId, UUID departmentId, StaffRole role, Instant createdAt) {
        this.id = id;
        this.userId = userId;
        this.organizationId = organizationId;
        this.departmentId = departmentId;
        this.role = role;
        this.createdAt = createdAt;
    }

    public UUID getId() { return id; }
    public UUID getUserId() { return userId; }
    public UUID getOrganizationId() { return organizationId; }
    public UUID getDepartmentId() { return departmentId; }
    public StaffRole getRole() { return role; }
    public Instant getCreatedAt() { return createdAt; }
}
