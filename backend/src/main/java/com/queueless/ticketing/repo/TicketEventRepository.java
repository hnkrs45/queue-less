package com.queueless.ticketing.repo;

import com.queueless.ticketing.domain.TicketEvent;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface TicketEventRepository extends JpaRepository<TicketEvent, UUID> {
    List<TicketEvent> findByTicketIdOrderByOccurredAtAsc(UUID ticketId);
}
