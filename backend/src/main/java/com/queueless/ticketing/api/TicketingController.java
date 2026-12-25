package com.queueless.ticketing.api;

import com.queueless.common.security.CurrentUser;
import com.queueless.ticketing.api.TicketingDtos.DeskCounterView;
import com.queueless.ticketing.api.TicketingDtos.FeedbackRequest;
import com.queueless.ticketing.api.TicketingDtos.JoinQueueRequest;
import com.queueless.ticketing.api.TicketingDtos.MissTicketRequest;
import com.queueless.ticketing.api.TicketingDtos.PublicBoardResponse;
import com.queueless.ticketing.api.TicketingDtos.QueueEventView;
import com.queueless.ticketing.api.TicketingDtos.QueueSnapshot;
import com.queueless.ticketing.api.TicketingDtos.ServicePublicResponse;
import com.queueless.ticketing.api.TicketingDtos.TicketResponse;
import com.queueless.ticketing.api.TicketingDtos.UpdateCounterRequest;
import com.queueless.ticketing.api.TicketingDtos.UpdateQueueStatusRequest;
import com.queueless.ticketing.service.TicketingService;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1")
public class TicketingController {

    private final TicketingService ticketingService;
    private final CurrentUser currentUser;

    public TicketingController(TicketingService ticketingService, CurrentUser currentUser) {
        this.ticketingService = ticketingService;
        this.currentUser = currentUser;
    }

    @GetMapping("/services/{id}")
    public ServicePublicResponse getPublicService(@PathVariable UUID id) {
        return ticketingService.getPublicService(id);
    }

    @PostMapping("/services/{id}/queues")
    public ResponseEntity<QueueSnapshot> openTodayQueue(@PathVariable UUID id) {
        UUID actorId = currentUser.requireUserId();
        QueueSnapshot snap = ticketingService.openTodayQueue(actorId, id);
        return ResponseEntity.status(201).body(snap);
    }

    @PatchMapping("/queues/{id}")
    public QueueSnapshot changeQueueStatus(
            @PathVariable UUID id,
            @Valid @RequestBody UpdateQueueStatusRequest req) {
        UUID actorId = currentUser.requireUserId();
        return ticketingService.changeQueueStatus(actorId, id, req.status(), req.reason());
    }

    @PostMapping("/queues/{id}/finalize")
    public QueueSnapshot finalizeQueue(@PathVariable UUID id) {
        UUID actorId = currentUser.requireUserId();
        return ticketingService.finalizeQueue(actorId, id);
    }

    @GetMapping("/queues/{id}/board")
    public PublicBoardResponse getPublicBoard(@PathVariable UUID id) {
        return ticketingService.getPublicBoard(id);
    }

    @GetMapping("/queues/{id}/events")
    public List<QueueEventView> getQueueEvents(@PathVariable UUID id) {
        UUID actorId = currentUser.requireUserId();
        return ticketingService.getQueueEvents(actorId, id);
    }

    @PostMapping("/queues/{id}/tickets")
    public ResponseEntity<TicketResponse> joinQueue(
            @PathVariable UUID id,
            @RequestHeader(value = "Idempotency-Key", required = false) String idempotencyKey,
            @RequestBody(required = false) JoinQueueRequest req) {
        UUID actorId = currentUser.requireUserId();
        TicketingService.CommandResult<TicketResponse> res =
                ticketingService.joinQueue(actorId, id, idempotencyKey, req);
        return ResponseEntity.status(res.httpStatus()).body(res.body());
    }

    @GetMapping("/me/tickets")
    public List<TicketResponse> getMyTickets() {
        return ticketingService.getMyTickets(currentUser.requireUserId());
    }

    @GetMapping("/tickets/{id}")
    public TicketResponse getTicket(@PathVariable UUID id) {
        return ticketingService.getTicket(currentUser.requireUserId(), id);
    }

    @PostMapping("/tickets/{id}/cancel")
    public TicketResponse cancelTicket(@PathVariable UUID id) {
        return ticketingService.cancelTicket(currentUser.requireUserId(), id);
    }

    @PostMapping("/tickets/{id}/start")
    public TicketResponse startTicket(@PathVariable UUID id) {
        return ticketingService.startTicket(currentUser.requireUserId(), id);
    }

    @PostMapping("/tickets/{id}/complete")
    public TicketResponse completeTicket(@PathVariable UUID id) {
        return ticketingService.completeTicket(currentUser.requireUserId(), id);
    }

    @PostMapping("/tickets/{id}/miss")
    public TicketResponse missTicket(
            @PathVariable UUID id,
            @Valid @RequestBody MissTicketRequest req) {
        return ticketingService.missTicket(currentUser.requireUserId(), id, req.reason());
    }

    @PostMapping("/tickets/{id}/recall")
    public TicketResponse recallTicket(@PathVariable UUID id) {
        return ticketingService.recallTicket(currentUser.requireUserId(), id);
    }

    @PostMapping("/tickets/{id}/feedback")
    public TicketResponse submitFeedback(
            @PathVariable UUID id,
            @Valid @RequestBody FeedbackRequest req) {
        return ticketingService.submitFeedback(currentUser.requireUserId(), id, req.rating(), req.comment());
    }

    @GetMapping("/me/counters")
    public List<DeskCounterView> getMyCounters() {
        return ticketingService.getMyCounters(currentUser.requireUserId());
    }

    @GetMapping("/counters/{id}")
    public DeskCounterView getCounterDesk(@PathVariable UUID id) {
        return ticketingService.getCounterDesk(currentUser.requireUserId(), id);
    }

    @PatchMapping("/counters/{id}")
    public DeskCounterView updateCounter(
            @PathVariable UUID id,
            @Valid @RequestBody UpdateCounterRequest req) {
        return ticketingService.updateCounter(currentUser.requireUserId(), id, req.open(), req.assignOperatorId());
    }

    @PostMapping("/counters/{id}/call-next")
    public ResponseEntity<TicketResponse> callNext(
            @PathVariable UUID id,
            @RequestHeader(value = "Idempotency-Key", required = false) String idempotencyKey,
            @RequestBody(required = false) Object body) {
        UUID actorId = currentUser.requireUserId();
        TicketingService.CommandResult<TicketResponse> res =
                ticketingService.callNext(actorId, id, idempotencyKey, body);
        if (res.httpStatus() == 204 || res.body() == null) {
            return ResponseEntity.status(204).build();
        }
        return ResponseEntity.status(res.httpStatus()).body(res.body());
    }
}
