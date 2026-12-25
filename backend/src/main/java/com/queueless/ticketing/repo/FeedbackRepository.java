package com.queueless.ticketing.repo;

import com.queueless.ticketing.domain.Feedback;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;
import java.util.UUID;

public interface FeedbackRepository extends JpaRepository<Feedback, UUID> {
    Optional<Feedback> findByTicketId(UUID ticketId);
    boolean existsByTicketId(UUID ticketId);
}
