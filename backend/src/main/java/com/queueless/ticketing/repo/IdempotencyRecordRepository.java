package com.queueless.ticketing.repo;

import com.queueless.ticketing.domain.IdempotencyRecord;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;
import java.util.UUID;

public interface IdempotencyRecordRepository extends JpaRepository<IdempotencyRecord, UUID> {
    Optional<IdempotencyRecord> findByActorIdAndRouteAndIdemKey(UUID actorId, String route, String idemKey);
}
