package com.queueless.ticketing.api;

import com.queueless.ticketing.domain.QueueStatus;
import com.queueless.ticketing.domain.TicketStatus;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.UUID;

public final class TicketingDtos {

    private TicketingDtos() {}

    public record QueueSnapshot(
            UUID id,
            UUID serviceId,
            LocalDate localDate,
            QueueStatus status,
            String pauseReason,
            int nextNumber,
            int issuedCount,
            int dailyCapacity,
            long revision,
            LocalTime openingTime,
            LocalTime closingTime,
            int graceSeconds,
            int defaultServiceMinutes,
            long waitingCount,
            long calledCount,
            long inServiceCount,
            Instant openedAt,
            Instant finalizedAt) {}

    public record ServicePublicResponse(
            UUID id,
            UUID departmentId,
            String departmentName,
            String name,
            String prefix,
            LocalTime openingTime,
            LocalTime closingTime,
            int dailyCapacity,
            int graceSeconds,
            int defaultServiceMinutes,
            boolean withinOperatingHours,
            LocalDate currentLocalDate,
            QueueSnapshot todayQueue,
            long waitingCount,
            int openCounterCount,
            String estimatedWaitLabel,
            BigDecimal estimatedWaitMinutes) {}

    public record TicketResponse(
            UUID id,
            UUID queueId,
            UUID serviceId,
            String serviceName,
            String departmentName,
            LocalDate localDate,
            int number,
            String code,
            TicketStatus status,
            Instant enteredAt,
            UUID counterId,
            String counterName,
            Instant calledAt,
            Instant startedAt,
            Instant endedAt,
            Instant missDeadlineAt,
            int recallCount,
            long queueRevision,
            QueueStatus queueStatus,
            Long peopleAhead,
            BigDecimal estimatedWaitMinutes,
            String estimatedWaitLabel,
            Integer feedbackRating,
            String feedbackComment,
            Instant serverTime) {}

    public record BoardCounterEntry(
            String counterName,
            String ticketCode,
            String ticketStatus) {}

    /**
     * Public board payload — strictly NO names, emails, user IDs, or ticket UUIDs.
     */
    public record PublicBoardResponse(
            UUID queueId,
            String serviceName,
            String prefix,
            QueueStatus status,
            String pauseReason,
            long revision,
            long waitingCount,
            List<BoardCounterEntry> counters,
            List<String> waitingCodes,
            Instant serverTime) {}

    public record QueueEventView(
            UUID id,
            UUID queueId,
            String action,
            UUID actorId,
            String actorDisplayName,
            Instant occurredAt,
            String reason) {}

    public record DeskCounterView(
            UUID id,
            UUID serviceId,
            String serviceName,
            String departmentName,
            String name,
            boolean open,
            UUID currentOperatorId,
            String currentOperatorName,
            UUID todayQueueId,
            QueueStatus todayQueueStatus,
            long todayQueueRevision,
            long waitingCount,
            TicketResponse activeTicket,
            List<TicketResponse> missedTickets) {}

    public record UpdateQueueStatusRequest(
            @NotNull QueueStatus status,
            @Size(max = 280) String reason) {}

    public record JoinQueueRequest(
            Boolean confirm) {}

    public record MissTicketRequest(
            @NotBlank @Size(max = 280) String reason) {}

    public record FeedbackRequest(
            @Min(1) @Max(5) int rating,
            @Size(max = 500) String comment) {}

    public record UpdateCounterRequest(
            Boolean open,
            UUID assignOperatorId) {}
}
