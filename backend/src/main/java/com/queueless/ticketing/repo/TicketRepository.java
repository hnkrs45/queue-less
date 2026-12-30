package com.queueless.ticketing.repo;

import com.queueless.ticketing.domain.Ticket;
import com.queueless.ticketing.domain.TicketStatus;
import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface TicketRepository extends JpaRepository<Ticket, UUID> {

    /** Plain projection query so we NEVER load a Ticket entity before locking daily_queues. */
    @Query("SELECT t.queueId FROM Ticket t WHERE t.id = :id")
    Optional<UUID> findQueueIdById(@Param("id") UUID id);

    @Query("SELECT t.counterId FROM Ticket t WHERE t.id = :id AND t.counterId IS NOT NULL")
    Optional<UUID> findCounterIdById(@Param("id") UUID id);

    @Query("SELECT t FROM Ticket t WHERE t.queueId = :queueId AND t.status = 'WAITING' ORDER BY t.enteredAt ASC, t.number ASC")
    List<Ticket> findFrontOfLine(@Param("queueId") UUID queueId, Pageable pageable);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT t FROM Ticket t WHERE t.id = :id")
    Optional<Ticket> findByIdForUpdate(@Param("id") UUID id);

    @Query("SELECT t FROM Ticket t WHERE t.queueId = :queueId AND t.status = 'WAITING' ORDER BY t.enteredAt ASC, t.number ASC")
    List<Ticket> findWaitingOrdered(@Param("queueId") UUID queueId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT t FROM Ticket t WHERE t.queueId = :queueId AND t.status = 'WAITING' ORDER BY t.enteredAt ASC, t.number ASC")
    List<Ticket> findNextWaitingForUpdate(@Param("queueId") UUID queueId, Pageable pageable);

    @Query("SELECT t FROM Ticket t WHERE t.counterId = :counterId AND t.status IN ('CALLED', 'IN_SERVICE')")
    Optional<Ticket> findActiveByCounterId(@Param("counterId") UUID counterId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT t FROM Ticket t WHERE t.counterId = :counterId AND t.status IN ('CALLED', 'IN_SERVICE')")
    Optional<Ticket> findActiveByCounterIdForUpdate(@Param("counterId") UUID counterId);

    @Query("SELECT t FROM Ticket t WHERE t.queueId = :queueId AND t.ownerId = :ownerId AND t.status IN ('WAITING', 'CALLED', 'IN_SERVICE')")
    Optional<Ticket> findActiveByQueueIdAndOwnerId(@Param("queueId") UUID queueId, @Param("ownerId") UUID ownerId);

    @Query("SELECT COUNT(t) FROM Ticket t WHERE t.queueId = :queueId AND t.status = :status")
    long countByQueueIdAndStatus(@Param("queueId") UUID queueId, @Param("status") TicketStatus status);

    @Query("SELECT COUNT(t) FROM Ticket t WHERE t.queueId = :queueId AND t.status IN :statuses")
    long countByQueueIdAndStatusIn(@Param("queueId") UUID queueId, @Param("statuses") Collection<TicketStatus> statuses);

    @Query("SELECT COUNT(t) FROM Ticket t WHERE t.queueId = :queueId AND t.status = 'WAITING' " +
            "AND (t.enteredAt < :enteredAt OR (t.enteredAt = :enteredAt AND t.number < :number))")
    long countAheadInQueue(
            @Param("queueId") UUID queueId,
            @Param("enteredAt") Instant enteredAt,
            @Param("number") int number);

    @Query("SELECT t FROM Ticket t WHERE t.queueId = :queueId AND t.status IN ('CALLED', 'IN_SERVICE')")
    List<Ticket> findOccupyingCountersInQueue(@Param("queueId") UUID queueId);

    @Query("SELECT t FROM Ticket t JOIN DailyQueue q ON t.queueId = q.id " +
            "WHERE q.serviceId = :serviceId AND t.status = 'COMPLETED' " +
            "AND t.startedAt IS NOT NULL AND t.endedAt IS NOT NULL " +
            "ORDER BY t.endedAt DESC")
    List<Ticket> findRecentCompletedForService(@Param("serviceId") UUID serviceId, Pageable pageable);

    List<Ticket> findByOwnerIdOrderByCreatedAtDesc(UUID ownerId);

    List<Ticket> findByQueueIdAndStatusOrderByUpdatedAtDesc(UUID queueId, TicketStatus status);

    @Query("SELECT t FROM Ticket t WHERE t.queueId = :queueId AND t.status IN ('CALLED', 'IN_SERVICE') AND t.counterId IN :counterIds")
    List<Ticket> findActiveByQueueIdAndCounterIdIn(@Param("queueId") UUID queueId, @Param("counterIds") Collection<UUID> counterIds);

    @Query("SELECT t FROM Ticket t WHERE t.queueId = :queueId AND t.status = 'WAITING'")
    List<Ticket> findAllWaitingByQueueId(@Param("queueId") UUID queueId);
}
