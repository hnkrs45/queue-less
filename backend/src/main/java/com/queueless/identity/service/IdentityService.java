package com.queueless.identity.service;

import com.queueless.identity.domain.StaffRole;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Public service interface for the identity module.
 * Other modules MUST depend on this interface, never identity repositories.
 */
public interface IdentityService {

    UserSummary getUser(UUID userId);

    Optional<UserSummary> findUserByEmail(String email);

    DepartmentSummary getDepartment(UUID departmentId);

    List<DepartmentSummary> listDepartments();

    List<StaffAssignmentSummary> getAssignmentsForUser(UUID userId);

    boolean isAdmin(UUID userId, UUID organizationId);

    boolean isAnyAdmin(UUID userId);

    boolean isOperatorForDepartment(UUID userId, UUID departmentId);

    boolean isStaffForDepartment(UUID userId, UUID departmentId);

    void requireAnyAdmin(UUID userId);

    void requireAdminForDepartment(UUID userId, UUID departmentId);

    void requireStaffForDepartment(UUID userId, UUID departmentId);

    OrganizationSummary getPrimaryOrganization();

    DepartmentSummary getOrCreateDefaultDepartment(UUID organizationId, String name);

    record OrganizationSummary(UUID id, String name) {}

    record DepartmentSummary(UUID id, UUID organizationId, String name) {}

    record UserSummary(UUID id, String email, String displayName) {}

    record StaffAssignmentSummary(UUID id, UUID userId, UUID organizationId, UUID departmentId, StaffRole role) {}
}
