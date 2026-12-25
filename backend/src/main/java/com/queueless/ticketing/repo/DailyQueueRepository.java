package com.queueless.ticketing.repo;

import com.queueless.ticketing.domain.DailyQueue;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface DailyQueueRepository extends JpaRepository<DailyQueue, UUID> {

    Optional<DailyQueue> findByServiceIdAndLocalDate(UUID serviceId, LocalDate localDate);

    List<DailyQueue> findByServiceIdOrderByLocalDateDesc(UUID serviceId);

    @Query("SELECT q.id FROM DailyQueue q WHERE q.serviceId = :serviceId AND q.localDate = :localDate")
    Optional<UUID> findIdByServiceIdAndLocalDate(@Param("serviceId") UUID serviceId, @Param("localDate") LocalDate localDate);

    @Query("SELECT q.serviceId FROM DailyQueue q WHERE q.id = :id")
    Optional<UUID> findServiceIdById(@Param("id") UUID id);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT q FROM DailyQueue q WHERE q.id = :id")
    Optional<DailyQueue> findByIdForUpdate(@Param("id") UUID id);
}
