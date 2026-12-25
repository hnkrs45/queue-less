package com.queueless.configuration.repo;

import com.queueless.configuration.domain.Counter;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface CounterRepository extends JpaRepository<Counter, UUID> {

    List<Counter> findByServiceIdOrderByNameAsc(UUID serviceId);

    List<Counter> findByServiceIdAndOpenTrueOrderByNameAsc(UUID serviceId);

    List<Counter> findByServiceIdInOrderByNameAsc(List<UUID> serviceIds);

    Optional<Counter> findByCurrentOperatorIdAndOpenTrue(UUID operatorId);

    @Query("SELECT c.serviceId FROM Counter c WHERE c.id = :id")
    Optional<UUID> findServiceIdById(@Param("id") UUID id);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT c FROM Counter c WHERE c.id = :id")
    Optional<Counter> findByIdForUpdate(@Param("id") UUID id);
}
