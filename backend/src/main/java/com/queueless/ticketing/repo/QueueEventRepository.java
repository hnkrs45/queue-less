package com.queueless.ticketing.repo;

import com.queueless.ticketing.domain.QueueEvent;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface QueueEventRepository extends JpaRepository<QueueEvent, UUID> {
    List<QueueEvent> findByQueueIdOrderByOccurredAtDesc(UUID queueId);
}
