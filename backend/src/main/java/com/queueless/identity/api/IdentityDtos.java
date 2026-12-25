package com.queueless.identity.api;

import com.queueless.identity.domain.StaffRole;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public final class IdentityDtos {

    private IdentityDtos() {}

    /**
     * Public registration request. Intentionally has NO role field;
     * unknown fields (such as "role") are ignored by Jackson and always create a visitor.
     */
    public record RegisterRequest(
            @NotBlank @Email @Size(max = 254) String email,
            @NotBlank @Size(min = 8, max = 128) String password,
            @NotBlank @Size(max = 120) String displayName) {}

    public record LoginRequest(
            @NotBlank @Email String email,
            @NotBlank String password) {}

    public record AuthResponse(
            String token,
            Instant expiresAt,
            MeResponse user) {}

    public record StaffAssignmentView(
            UUID id,
            UUID userId,
            UUID organizationId,
            UUID departmentId,
            StaffRole role) {}

    public record MeResponse(
            UUID id,
            String email,
            String displayName,
            List<StaffAssignmentView> assignments) {}

    public record CreateDepartmentRequest(
            UUID organizationId,
            @NotBlank @Size(max = 160) String name) {}

    public record DepartmentResponse(
            UUID id,
            UUID organizationId,
            String name) {}

    public record CreateStaffAssignmentRequest(
            @NotNull UUID userId,
            UUID organizationId,
            UUID departmentId,
            @NotNull StaffRole role) {}

    public record UserView(
            UUID id,
            String email,
            String displayName) {}
}
