package com.queueless.identity.repo;

import com.queueless.identity.domain.Department;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface DepartmentRepository extends JpaRepository<Department, UUID> {
    List<Department> findByOrganizationIdOrderByNameAsc(UUID organizationId);
}
