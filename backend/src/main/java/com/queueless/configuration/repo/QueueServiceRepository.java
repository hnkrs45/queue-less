package com.queueless.configuration.repo;

import com.queueless.configuration.domain.QueueServiceEntity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface QueueServiceRepository extends JpaRepository<QueueServiceEntity, UUID> {
    List<QueueServiceEntity> findByDepartmentIdOrderByNameAsc(UUID departmentId);
}
