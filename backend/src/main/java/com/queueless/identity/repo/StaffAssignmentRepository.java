package com.queueless.identity.repo;

import com.queueless.identity.domain.StaffAssignment;
import com.queueless.identity.domain.StaffRole;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface StaffAssignmentRepository extends JpaRepository<StaffAssignment, UUID> {
    List<StaffAssignment> findByUserId(UUID userId);
    List<StaffAssignment> findByOrganizationId(UUID organizationId);
    boolean existsByRole(StaffRole role);
    boolean existsByUserIdAndRoleAndOrganizationId(UUID userId, StaffRole role, UUID organizationId);
    boolean existsByUserIdAndRoleAndDepartmentId(UUID userId, StaffRole role, UUID departmentId);
}
