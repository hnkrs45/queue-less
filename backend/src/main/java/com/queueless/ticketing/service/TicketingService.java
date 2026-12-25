package com.queueless.ticketing.service;

import com.queueless.ticketing.api.TicketingDtos.DeskCounterView;
import com.queueless.ticketing.api.TicketingDtos.PublicBoardResponse;
import com.queueless.ticketing.api.TicketingDtos.QueueEventView;
import com.queueless.ticketing.api.TicketingDtos.QueueSnapshot;
import com.queueless.ticketing.api.TicketingDtos.ServicePublicResponse;
import com.queueless.ticketing.api.TicketingDtos.TicketResponse;
import com.queueless.ticketing.domain.QueueStatus;

import java.util.List;
import java.util.UUID;

/**
 * Public service interface for the ticketing module.
 */
public interface TicketingService {

    ServicePublicResponse getPublicService(UUID serviceId);

    QueueSnapshot openTodayQueue(UUID actorId, UUID serviceId);

    QueueSnapshot changeQueueStatus(UUID actorId, UUID queueId, QueueStatus newStatus, String reason);

    QueueSnapshot finalizeQueue(UUID actorId, UUID queueId);

    PublicBoardResponse getPublicBoard(UUID queueId);

    List<QueueEventView> getQueueEvents(UUID actorId, UUID queueId);

    CommandResult<TicketResponse> joinQueue(UUID actorId, UUID queueId, String idempotencyKey, Object rawPayload);

    CommandResult<TicketResponse> callNext(UUID actorId, UUID counterId, String idempotencyKey, Object rawPayload);

    DeskCounterView updateCounter(UUID actorId, UUID counterId, Boolean open, UUID assignOperatorId);

    List<DeskCounterView> getMyCounters(UUID actorId);

    DeskCounterView getCounterDesk(UUID actorId, UUID counterId);

    TicketResponse getTicket(UUID actorId, UUID ticketId);

    List<TicketResponse> getMyTickets(UUID actorId);

    TicketResponse cancelTicket(UUID actorId, UUID ticketId);

    TicketResponse startTicket(UUID actorId, UUID ticketId);

    TicketResponse completeTicket(UUID actorId, UUID ticketId);

    TicketResponse missTicket(UUID actorId, UUID ticketId, String reason);

    TicketResponse recallTicket(UUID actorId, UUID ticketId);

    TicketResponse submitFeedback(UUID actorId, UUID ticketId, int rating, String comment);

    record CommandResult<T>(int httpStatus, T body) {}
}
