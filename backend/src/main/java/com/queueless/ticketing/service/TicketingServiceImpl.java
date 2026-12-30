package com.queueless.ticketing.service;

import com.queueless.common.error.ApiException;
import com.queueless.configuration.service.ConfigurationService;
import com.queueless.configuration.service.ConfigurationService.CounterSummary;
import com.queueless.configuration.service.ConfigurationService.ServiceSummary;
import com.queueless.identity.service.IdentityService;
import com.queueless.ticketing.api.TicketingDtos.BoardCounterEntry;
import com.queueless.ticketing.api.TicketingDtos.DeskCounterView;
import com.queueless.ticketing.api.TicketingDtos.PublicBoardResponse;
import com.queueless.ticketing.api.TicketingDtos.QueueEventView;
import com.queueless.ticketing.api.TicketingDtos.QueueSnapshot;
import com.queueless.ticketing.api.TicketingDtos.ServicePublicResponse;
import com.queueless.ticketing.api.TicketingDtos.TicketResponse;
import com.queueless.ticketing.domain.DailyQueue;
import com.queueless.ticketing.domain.Feedback;
import com.queueless.ticketing.domain.IdempotencyRecord;
import com.queueless.ticketing.domain.QueueEvent;
import com.queueless.ticketing.domain.QueueStatus;
import com.queueless.ticketing.domain.Ticket;
import com.queueless.ticketing.domain.TicketEvent;
import com.queueless.ticketing.domain.TicketStatus;
import com.queueless.ticketing.repo.DailyQueueRepository;
import com.queueless.ticketing.repo.FeedbackRepository;
import com.queueless.ticketing.repo.QueueEventRepository;
import com.queueless.ticketing.repo.TicketEventRepository;
import com.queueless.ticketing.repo.TicketRepository;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Collectors;

@Service
public class TicketingServiceImpl implements TicketingService {

    private static final String DAY_ENDED_REASON = "DAY_ENDED";

    private final DailyQueueRepository queueRepository;
    private final TicketRepository ticketRepository;
    private final TicketEventRepository ticketEventRepository;
    private final QueueEventRepository queueEventRepository;
    private final FeedbackRepository feedbackRepository;
    private final ConfigurationService configurationService;
    private final IdentityService identityService;
    private final IdempotencyHelper idempotencyHelper;
    private final TransactionRetryExecutor retryExecutor;
    private final ApplicationEventPublisher eventPublisher;
    private final Clock clock;
    private final ZoneId zoneId;

    public TicketingServiceImpl(
            DailyQueueRepository queueRepository,
            TicketRepository ticketRepository,
            TicketEventRepository ticketEventRepository,
            QueueEventRepository queueEventRepository,
            FeedbackRepository feedbackRepository,
            ConfigurationService configurationService,
            IdentityService identityService,
            IdempotencyHelper idempotencyHelper,
            TransactionRetryExecutor retryExecutor,
            ApplicationEventPublisher eventPublisher,
            Clock clock,
            @Value("${app.timezone:Asia/Kolkata}") String timezone) {
        this.queueRepository = queueRepository;
        this.ticketRepository = ticketRepository;
        this.ticketEventRepository = ticketEventRepository;
        this.queueEventRepository = queueEventRepository;
        this.feedbackRepository = feedbackRepository;
        this.configurationService = configurationService;
        this.identityService = identityService;
        this.idempotencyHelper = idempotencyHelper;
        this.retryExecutor = retryExecutor;
        this.eventPublisher = eventPublisher;
        this.clock = clock;
        this.zoneId = ZoneId.of(timezone);
    }

    // -------------------------------------------------------------------------
    // Public reads
    // -------------------------------------------------------------------------

    @Override
    @Transactional(readOnly = true)
    public ServicePublicResponse getPublicService(UUID serviceId) {
        ServiceSummary svc = configurationService.getService(serviceId);
        ZonedDateTime localNow = nowInZone();
        LocalDate today = localNow.toLocalDate();
        LocalTime nowTime = localNow.toLocalTime();

        Optional<DailyQueue> activeQueueOpt = findTodayOrLatestOpenQueue(serviceId, today);
        QueueSnapshot queueSnap = activeQueueOpt.map(this::buildQueueSnapshot).orElse(null);

        boolean withinHours = activeQueueOpt
                .map(q -> isWithinHours(nowTime, q.getOpeningTime(), q.getClosingTime()))
                .orElseGet(() -> isWithinHours(nowTime, svc.openingTime(), svc.closingTime()));

        long waitingCount = queueSnap != null ? queueSnap.waitingCount() : 0L;
        List<CounterSummary> openCounters = configurationService.listOpenCountersForService(serviceId);
        int openCount = openCounters.size();

        WaitEstimateCalculator.EstimateResult est = null;
        if (activeQueueOpt.isPresent()) {
            DailyQueue q = activeQueueOpt.get();
            boolean paused = q.getStatus() == QueueStatus.PAUSED;
            BigDecimal mean = computeServiceMean(serviceId, q.getDefaultServiceMinutes());
            int busyCount = countBusyOpenCounters(q.getId(), openCounters);
            est = WaitEstimateCalculator.estimate(mean, openCount, busyCount, waitingCount, paused);
        }

        return new ServicePublicResponse(
                svc.id(),
                svc.departmentId(),
                svc.departmentName(),
                svc.name(),
                svc.prefix(),
                svc.openingTime(),
                svc.closingTime(),
                svc.dailyCapacity(),
                svc.graceSeconds(),
                svc.defaultServiceMinutes(),
                withinHours,
                today,
                queueSnap,
                waitingCount,
                openCount,
                est != null ? est.label() : null,
                est != null ? est.exactMinutes() : null);
    }

    @Override
    @Transactional(readOnly = true)
    public PublicBoardResponse getPublicBoard(UUID queueId) {
        DailyQueue queue = queueRepository.findById(queueId)
                .orElseThrow(() -> ApiException.notFound("QUEUE_NOT_FOUND", "Queue not found."));
        ServiceSummary svc = configurationService.getService(queue.getServiceId());
        List<CounterSummary> counters = configurationService.listCountersForService(queue.getServiceId());
        List<Ticket> occupying = ticketRepository.findOccupyingCountersInQueue(queueId);
        Map<UUID, Ticket> byCounter = occupying.stream()
                .filter(t -> t.getCounterId() != null)
                .collect(Collectors.toMap(Ticket::getCounterId, t -> t, (a, b) -> a));

        // Strictly NO names, emails, user IDs, or ticket UUIDs
        List<BoardCounterEntry> counterEntries = counters.stream()
                .map(c -> {
                    Ticket t = byCounter.get(c.id());
                    return new BoardCounterEntry(
                            c.name(),
                            t != null ? t.getCode() : null,
                            t != null ? t.getStatus().name() : (c.open() ? "IDLE" : "CLOSED"));
                })
                .toList();

        List<String> waitingCodes = ticketRepository.findWaitingOrdered(queueId).stream()
                .map(Ticket::getCode)
                .toList();

        return new PublicBoardResponse(
                queue.getId(),
                svc.name(),
                svc.prefix(),
                queue.getStatus(),
                queue.getPauseReason(),
                queue.getRevision(),
                waitingCodes.size(),
                counterEntries,
                waitingCodes,
                clock.instant());
    }

    @Override
    @Transactional(readOnly = true)
    public List<QueueEventView> getQueueEvents(UUID actorId, UUID queueId) {
        DailyQueue queue = queueRepository.findById(queueId)
                .orElseThrow(() -> ApiException.notFound("QUEUE_NOT_FOUND", "Queue not found."));
        ServiceSummary svc = configurationService.getService(queue.getServiceId());
        identityService.requireStaffForDepartment(actorId, svc.departmentId());

        return queueEventRepository.findByQueueIdOrderByOccurredAtDesc(queueId).stream()
                .map(e -> {
                    String name = identityService.getUser(e.getActorId()).displayName();
                    return new QueueEventView(e.getId(), e.getQueueId(), e.getAction(), e.getActorId(), name, e.getOccurredAt(), e.getReason());
                })
                .toList();
    }

    // -------------------------------------------------------------------------
    // Admin queue lifecycle
    // -------------------------------------------------------------------------

    @Override
    public QueueSnapshot openTodayQueue(UUID actorId, UUID serviceId) {
        return retryExecutor.execute(() -> {
            ServiceSummary svc = configurationService.getService(serviceId);
            identityService.requireAdminForDepartment(actorId, svc.departmentId());

            LocalDate today = nowInZone().toLocalDate();
            Optional<DailyQueue> existing = queueRepository.findByServiceIdAndLocalDate(serviceId, today);
            if (existing.isPresent()) {
                return buildQueueSnapshot(existing.get());
            }

            // One queue is worked at a time. Opening today over an unfinished day would leave that day's
            // visitors unreachable from the desk, so the earlier day is drained and finalized first.
            boolean earlierDayUnfinished = queueRepository.findByServiceIdOrderByLocalDateDesc(serviceId).stream()
                    .anyMatch(q -> q.getStatus() != QueueStatus.FINALIZED);
            if (earlierDayUnfinished) {
                throw ApiException.conflict("PREVIOUS_DAY_NOT_FINALIZED",
                        "An earlier day is still unfinished. Close and finalize it before opening today's queue.");
            }

            Instant now = clock.instant();
            DailyQueue queue = new DailyQueue(
                    UUID.randomUUID(),
                    serviceId,
                    today,
                    svc.openingTime(),
                    svc.closingTime(),
                    svc.dailyCapacity(),
                    svc.graceSeconds(),
                    svc.defaultServiceMinutes(),
                    now);
            queue.bumpRevision();
            queueRepository.saveAndFlush(queue);
            queueEventRepository.save(new QueueEvent(UUID.randomUUID(), queue.getId(), "OPENED", actorId, now, null));
            eventPublisher.publishEvent(new QueueChangedEvent(queue.getId(), queue.getRevision(), null, null));
            return buildQueueSnapshot(queue);
        });
    }

    @Override
    public QueueSnapshot changeQueueStatus(UUID actorId, UUID queueId, QueueStatus newStatus, String reason) {
        return retryExecutor.execute(() -> {
            // 1. Lock daily_queues row FIRST
            DailyQueue queue = queueRepository.findByIdForUpdate(queueId)
                    .orElseThrow(() -> ApiException.notFound("QUEUE_NOT_FOUND", "Queue not found."));
            ServiceSummary svc = configurationService.getService(queue.getServiceId());
            identityService.requireAdminForDepartment(actorId, svc.departmentId());

            if (queue.getStatus() == QueueStatus.FINALIZED) {
                throw ApiException.conflict("QUEUE_FINALIZED", "A finalized queue cannot be changed.");
            }
            if (newStatus == QueueStatus.FINALIZED) {
                throw ApiException.conflict("USE_FINALIZE_ENDPOINT", "Use POST /queues/{id}/finalize to finalize a queue.");
            }
            if (newStatus == QueueStatus.PAUSED && (reason == null || reason.isBlank())) {
                throw ApiException.badRequest("PAUSE_REASON_REQUIRED", "A reason is required to pause the queue.");
            }

            String trimmedReason = (reason == null || reason.isBlank()) ? null : reason.trim();
            Instant now = clock.instant();
            queue.setStatus(newStatus, trimmedReason);
            queue.bumpRevision();
            queueRepository.saveAndFlush(queue);

            queueEventRepository.save(new QueueEvent(
                    UUID.randomUUID(), queue.getId(), "STATUS_" + newStatus.name(), actorId, now, trimmedReason));
            eventPublisher.publishEvent(new QueueChangedEvent(queue.getId(), queue.getRevision(), null, null));
            alertVisitorsNearTurn(queue, svc);
            return buildQueueSnapshot(queue);
        });
    }

    @Override
    public QueueSnapshot finalizeQueue(UUID actorId, UUID queueId) {
        return retryExecutor.execute(() -> {
            // 1. Lock daily_queues row FIRST
            DailyQueue queue = queueRepository.findByIdForUpdate(queueId)
                    .orElseThrow(() -> ApiException.notFound("QUEUE_NOT_FOUND", "Queue not found."));
            ServiceSummary svc = configurationService.getService(queue.getServiceId());
            identityService.requireAdminForDepartment(actorId, svc.departmentId());

            if (queue.getStatus() == QueueStatus.FINALIZED) {
                throw ApiException.conflict("QUEUE_ALREADY_FINALIZED", "Queue is already finalized.");
            }
            if (queue.getStatus() != QueueStatus.CLOSED) {
                throw ApiException.conflict("QUEUE_MUST_BE_CLOSED", "Queue must be CLOSED before finalizing.");
            }

            long activeDeskTickets = ticketRepository.countByQueueIdAndStatusIn(
                    queueId, List.of(TicketStatus.CALLED, TicketStatus.IN_SERVICE));
            if (activeDeskTickets > 0) {
                throw ApiException.conflict(
                        "ACTIVE_TICKETS_REMAIN",
                        "Cannot finalize while CALLED or IN_SERVICE tickets remain.");
            }

            Instant now = clock.instant();
            List<Ticket> leftoverWaiting = ticketRepository.findAllWaitingByQueueId(queueId);
            for (Ticket t : leftoverWaiting) {
                TicketStatus from = t.getStatus();
                t.cancel(now);
                ticketRepository.save(t);
                publishAlert(TicketAlertEvent.Kind.DAY_ENDED, t, queue, svc, null);
                ticketEventRepository.save(new TicketEvent(
                        UUID.randomUUID(), t.getId(), from, TicketStatus.CANCELLED, actorId, now, DAY_ENDED_REASON));
            }

            queue.markFinalized(now);
            queue.bumpRevision();
            queueRepository.saveAndFlush(queue);
            queueEventRepository.save(new QueueEvent(
                    UUID.randomUUID(),
                    queueId,
                    "FINALIZED",
                    actorId,
                    now,
                    "Cancelled " + leftoverWaiting.size() + " waiting ticket(s) with reason " + DAY_ENDED_REASON));
            eventPublisher.publishEvent(new QueueChangedEvent(queueId, queue.getRevision(), null, null));
            return buildQueueSnapshot(queue);
        });
    }

    // -------------------------------------------------------------------------
    // Visitor join & reads
    // -------------------------------------------------------------------------

    @Override
    public CommandResult<TicketResponse> joinQueue(UUID actorId, UUID queueId, String idempotencyKey, Object rawPayload) {
        String key = idempotencyHelper.requireValidKey(idempotencyKey);
        String route = "POST /api/v1/queues/" + queueId + "/tickets";
        String payloadHash = idempotencyHelper.hashPayload(rawPayload);

        return retryExecutor.execute(() -> {
            // 1. Lock daily_queues row FIRST (no entity loaded beforehand!)
            DailyQueue queue = queueRepository.findByIdForUpdate(queueId)
                    .orElseThrow(() -> ApiException.notFound("QUEUE_NOT_FOUND", "Queue not found."));

            // 2. Check idempotency record BEFORE checking eligibility
            Optional<IdempotencyRecord> replay = idempotencyHelper.checkExisting(actorId, route, key, payloadHash);
            if (replay.isPresent()) {
                IdempotencyRecord rec = replay.get();
                TicketResponse saved = idempotencyHelper.deserialize(rec.getResponseBody(), TicketResponse.class);
                return new CommandResult<>(rec.getResponseStatus(), saved);
            }

            // 3. Second join by a visitor with an active ticket returns 200 with existing ticket
            Optional<Ticket> existingActive = ticketRepository.findActiveByQueueIdAndOwnerId(queueId, actorId);
            if (existingActive.isPresent()) {
                TicketResponse resp = buildTicketResponse(existingActive.get(), queue);
                idempotencyHelper.saveResult(actorId, route, key, payloadHash, 200, resp);
                return new CommandResult<>(200, resp);
            }

            // 4. Recheck eligibility rules against locked queue snapshot
            ZonedDateTime localNow = nowInZone();
            if (!queue.getLocalDate().equals(localNow.toLocalDate())) {
                throw ApiException.conflict("QUEUE_WRONG_DATE", "Cannot join a queue from another date.");
            }
            if (queue.getStatus() != QueueStatus.OPEN) {
                throw ApiException.conflict("QUEUE_NOT_OPEN", "Queue is not currently accepting new visitors.");
            }
            if (!isWithinHours(localNow.toLocalTime(), queue.getOpeningTime(), queue.getClosingTime())) {
                throw ApiException.conflict("OUTSIDE_OPERATING_HOURS", "Queue is outside operating hours.");
            }
            if (queue.issuedCount() >= queue.getDailyCapacity()) {
                throw ApiException.conflict("DAILY_CAPACITY_REACHED", "Daily ticket limit has been reached.");
            }

            // 5. Issue ticket, write event, bump revision, save idempotency record
            ServiceSummary svc = configurationService.getService(queue.getServiceId());
            int number = queue.allocateNextNumber();
            String code = formatCode(svc.prefix(), number);
            Instant now = clock.instant();

            Ticket ticket = new Ticket(UUID.randomUUID(), queueId, actorId, number, code, now);
            ticketRepository.saveAndFlush(ticket);
            ticketEventRepository.save(new TicketEvent(
                    UUID.randomUUID(), ticket.getId(), null, TicketStatus.WAITING, actorId, now, null));

            queue.bumpRevision();
            queueRepository.saveAndFlush(queue);

            TicketResponse resp = buildTicketResponse(ticket, queue);
            idempotencyHelper.saveResult(actorId, route, key, payloadHash, 201, resp);

            // 6. Publish AFTER_COMMIT event
            eventPublisher.publishEvent(new QueueChangedEvent(queueId, queue.getRevision(), actorId, ticket.getStatus().name()));
            alertVisitorsNearTurn(queue, svc);
            return new CommandResult<>(201, resp);
        });
    }

    @Override
    @Transactional(readOnly = true)
    public TicketResponse getTicket(UUID actorId, UUID ticketId) {
        Ticket ticket = ticketRepository.findById(ticketId)
                .orElseThrow(() -> ApiException.notFound("TICKET_NOT_FOUND", "Ticket not found."));
        DailyQueue queue = queueRepository.findById(ticket.getQueueId())
                .orElseThrow(() -> ApiException.notFound("QUEUE_NOT_FOUND", "Queue not found."));
        ServiceSummary svc = configurationService.getService(queue.getServiceId());

        if (!ticket.getOwnerId().equals(actorId) && !identityService.isStaffForDepartment(actorId, svc.departmentId())) {
            throw ApiException.forbidden("FORBIDDEN", "You do not have access to this ticket.");
        }
        return buildTicketResponse(ticket, queue);
    }

    @Override
    @Transactional(readOnly = true)
    public List<TicketResponse> getMyTickets(UUID actorId) {
        return ticketRepository.findByOwnerIdOrderByCreatedAtDesc(actorId).stream()
                .map(t -> {
                    DailyQueue q = queueRepository.findById(t.getQueueId())
                            .orElseThrow(() -> ApiException.notFound("QUEUE_NOT_FOUND", "Queue not found."));
                    return buildTicketResponse(t, q);
                })
                .toList();
    }

    // -------------------------------------------------------------------------
    // Operator desk & counters
    // -------------------------------------------------------------------------

    @Override
    public DeskCounterView updateCounter(UUID actorId, UUID counterId, Boolean open, UUID assignOperatorId) {
        return retryExecutor.execute(() -> {
            // 1. Plain projection queries to find queueId WITHOUT loading Counter or Ticket entities first
            UUID serviceId = configurationService.getServiceIdForCounter(counterId);
            Optional<UUID> queueIdOpt = findQueueIdToLockForService(serviceId);
            DailyQueue lockedQueue = queueIdOpt
                    .flatMap(queueRepository::findByIdForUpdate)
                    .orElse(null);

            // 2. Lock counter
            CounterSummary counter = configurationService.lockCounter(counterId);
            ServiceSummary svc = configurationService.getService(serviceId);

            boolean isAdmin = identityService.isAdmin(actorId, identityService.getDepartment(svc.departmentId()).organizationId());
            if (assignOperatorId != null) {
                if (!isAdmin) {
                    throw ApiException.forbidden("FORBIDDEN", "Only an administrator can reassign a counter.");
                }
                if (!identityService.isStaffForDepartment(assignOperatorId, svc.departmentId())) {
                    throw ApiException.badRequest("INVALID_OPERATOR", "Target user is not staff for this department.");
                }
            } else {
                identityService.requireStaffForDepartment(actorId, svc.departmentId());
            }

            UUID targetOperator = assignOperatorId != null ? assignOperatorId : counter.currentOperatorId();
            boolean targetOpen = open != null ? open : counter.open();

            // 3. Lock active ticket on this counter if any
            Optional<Ticket> activeOpt = ticketRepository.findActiveByCounterIdForUpdate(counterId);

            if (open != null) {
                if (open) {
                    // Opening a counter binds it to the operator (self or admin-assigned)
                    UUID op = assignOperatorId != null ? assignOperatorId : actorId;
                    Optional<CounterSummary> otherOpen = configurationService.findOpenCounterByOperator(op);
                    if (otherOpen.isPresent() && !otherOpen.get().id().equals(counterId)) {
                        throw ApiException.conflict(
                                "OPERATOR_ALREADY_HAS_OPEN_COUNTER",
                                "Operator already holds another open counter.");
                    }
                    if (counter.open() && counter.currentOperatorId() != null
                            && !counter.currentOperatorId().equals(op) && !isAdmin) {
                        throw ApiException.conflict("COUNTER_HELD_BY_OTHER", "This counter is currently held by another operator.");
                    }
                    targetOperator = op;
                    targetOpen = true;
                } else {
                    // Closing requires an idle counter
                    if (activeOpt.isPresent()) {
                        throw ApiException.conflict("COUNTER_BUSY", "Cannot close a counter with an active ticket.");
                    }
                    if (counter.open() && counter.currentOperatorId() != null
                            && !counter.currentOperatorId().equals(actorId) && !isAdmin) {
                        throw ApiException.forbidden("FORBIDDEN", "Only the holding operator or an administrator can close this counter.");
                    }
                    targetOpen = false;
                    targetOperator = null;
                }
            } else if (assignOperatorId != null && targetOpen) {
                Optional<CounterSummary> otherOpen = configurationService.findOpenCounterByOperator(assignOperatorId);
                if (otherOpen.isPresent() && !otherOpen.get().id().equals(counterId)) {
                    throw ApiException.conflict(
                            "OPERATOR_ALREADY_HAS_OPEN_COUNTER",
                            "Target operator already holds another open counter.");
                }
            }

            CounterSummary updated = configurationService.saveCounterState(counterId, targetOpen, targetOperator);
            if (lockedQueue != null) {
                lockedQueue.bumpRevision();
                queueRepository.saveAndFlush(lockedQueue);
                eventPublisher.publishEvent(new QueueChangedEvent(lockedQueue.getId(), lockedQueue.getRevision(), null, null));
            }
            return buildDeskCounterView(updated, svc, lockedQueue);
        });
    }

    @Override
    public CommandResult<TicketResponse> callNext(UUID actorId, UUID counterId, String idempotencyKey, Object rawPayload) {
        String key = idempotencyHelper.requireValidKey(idempotencyKey);
        String route = "POST /api/v1/counters/" + counterId + "/call-next";
        String payloadHash = idempotencyHelper.hashPayload(rawPayload);

        return retryExecutor.execute(() -> {
            // 1. Plain projections ONLY
            UUID serviceId = configurationService.getServiceIdForCounter(counterId);
            UUID queueId = findQueueIdToLockForService(serviceId)
                    .orElseThrow(() -> ApiException.conflict("NO_ACTIVE_QUEUE", "No open queue exists for this service."));

            // 2. Strict lock order: daily_queues -> counters -> tickets
            DailyQueue queue = queueRepository.findByIdForUpdate(queueId)
                    .orElseThrow(() -> ApiException.notFound("QUEUE_NOT_FOUND", "Queue not found."));
            CounterSummary counter = configurationService.lockCounter(counterId);

            // 3. Idempotency check BEFORE eligibility checks
            Optional<IdempotencyRecord> replay = idempotencyHelper.checkExisting(actorId, route, key, payloadHash);
            if (replay.isPresent()) {
                IdempotencyRecord rec = replay.get();
                TicketResponse saved = idempotencyHelper.deserialize(rec.getResponseBody(), TicketResponse.class);
                return new CommandResult<>(rec.getResponseStatus(), saved);
            }

            // 4. Recheck authorization & state
            ServiceSummary svc = configurationService.getService(serviceId);
            identityService.requireStaffForDepartment(actorId, svc.departmentId());

            if (queue.getStatus() != QueueStatus.OPEN && queue.getStatus() != QueueStatus.CLOSED) {
                throw ApiException.conflict("QUEUE_CANNOT_CALL_NEXT", "Cannot call next while queue is " + queue.getStatus() + ".");
            }
            if (!counter.open()) {
                throw ApiException.conflict("COUNTER_CLOSED", "Counter must be open before calling the next visitor.");
            }
            if (counter.currentOperatorId() == null || !counter.currentOperatorId().equals(actorId)) {
                throw ApiException.forbidden("COUNTER_NOT_HELD", "You must hold this open counter to call the next ticket.");
            }
            if (ticketRepository.findActiveByCounterIdForUpdate(counterId).isPresent()) {
                throw ApiException.conflict("COUNTER_BUSY", "This counter already has an active ticket.");
            }

            // 5. Lock next waiting ticket by (entered_at, number)
            List<Ticket> nextList = ticketRepository.findNextWaitingForUpdate(queueId, PageRequest.of(0, 1));
            if (nextList.isEmpty()) {
                idempotencyHelper.saveResult(actorId, route, key, payloadHash, 204, null);
                return new CommandResult<>(204, null);
            }

            Ticket ticket = nextList.getFirst();
            Instant now = clock.instant();
            TicketStatus from = ticket.getStatus();
            ticket.callTo(counterId, now);
            ticketRepository.saveAndFlush(ticket);
            ticketEventRepository.save(new TicketEvent(
                    UUID.randomUUID(), ticket.getId(), from, TicketStatus.CALLED, actorId, now, null));

            queue.bumpRevision();
            queueRepository.saveAndFlush(queue);

            TicketResponse resp = buildTicketResponse(ticket, queue);
            idempotencyHelper.saveResult(actorId, route, key, payloadHash, 200, resp);

            // 6. Publish AFTER_COMMIT
            eventPublisher.publishEvent(new QueueChangedEvent(queueId, queue.getRevision(), ticket.getOwnerId(), ticket.getStatus().name()));
            publishAlert(TicketAlertEvent.Kind.CALLED, ticket, queue, svc, counter.name());
            alertVisitorsNearTurn(queue, svc);
            return new CommandResult<>(200, resp);
        });
    }

    @Override
    @Transactional(readOnly = true)
    public List<DeskCounterView> getMyCounters(UUID actorId) {
        return configurationService.listServices().stream()
                .filter(s -> identityService.isStaffForDepartment(actorId, s.departmentId()))
                .flatMap(s -> {
                    DailyQueue q = findTodayOrLatestOpenQueue(s.id(), nowInZone().toLocalDate()).orElse(null);
                    return configurationService.listCountersForService(s.id()).stream()
                            .map(c -> buildDeskCounterView(c, s, q));
                })
                .toList();
    }

    @Override
    @Transactional(readOnly = true)
    public DeskCounterView getCounterDesk(UUID actorId, UUID counterId) {
        CounterSummary counter = configurationService.getCounter(counterId);
        ServiceSummary svc = configurationService.getService(counter.serviceId());
        identityService.requireStaffForDepartment(actorId, svc.departmentId());
        DailyQueue q = findTodayOrLatestOpenQueue(svc.id(), nowInZone().toLocalDate()).orElse(null);
        return buildDeskCounterView(counter, svc, q);
    }

    // -------------------------------------------------------------------------
    // Ticket transitions
    // -------------------------------------------------------------------------

    @Override
    public TicketResponse cancelTicket(UUID actorId, UUID ticketId) {
        return retryExecutor.execute(() -> {
            LockedTicket locked = lockTicket(ticketId);
            UUID queueId = locked.queue().getId();
            DailyQueue queue = locked.queue();
            Ticket ticket = locked.ticket();

            if (!ticket.getOwnerId().equals(actorId)) {
                throw ApiException.forbidden("FORBIDDEN", "Only the ticket owner can cancel this ticket.");
            }
            if (queue.getStatus() == QueueStatus.FINALIZED) {
                throw ApiException.conflict("QUEUE_FINALIZED", "Cannot cancel a ticket in a finalized queue.");
            }
            if (ticket.getStatus() != TicketStatus.WAITING && ticket.getStatus() != TicketStatus.CALLED) {
                throw ApiException.conflict("INVALID_TRANSITION", "Cannot cancel a ticket in status " + ticket.getStatus() + ".");
            }

            Instant now = clock.instant();
            TicketStatus from = ticket.getStatus();
            ticket.cancel(now);
            ticketRepository.saveAndFlush(ticket);
            ticketEventRepository.save(new TicketEvent(
                    UUID.randomUUID(), ticket.getId(), from, TicketStatus.CANCELLED, actorId, now, null));

            queue.bumpRevision();
            queueRepository.saveAndFlush(queue);

            eventPublisher.publishEvent(new QueueChangedEvent(queueId, queue.getRevision(), ticket.getOwnerId(), ticket.getStatus().name()));
            alertVisitorsNearTurn(queue, configurationService.getService(queue.getServiceId()));
            return buildTicketResponse(ticket, queue);
        });
    }

    @Override
    public TicketResponse startTicket(UUID actorId, UUID ticketId) {
        return retryExecutor.execute(() -> {
            LockedTicket locked = lockTicket(ticketId);
            UUID queueId = locked.queue().getId();
            DailyQueue queue = locked.queue();
            Ticket ticket = locked.ticket();

            if (queue.getStatus() == QueueStatus.FINALIZED) {
                throw ApiException.conflict("QUEUE_FINALIZED", "Queue is finalized.");
            }
            if (ticket.getStatus() != TicketStatus.CALLED) {
                throw ApiException.conflict("INVALID_TRANSITION", "Cannot start service for a ticket in status " + ticket.getStatus() + ".");
            }
            requireCounterHolder(actorId, locked.counter());

            Instant now = clock.instant();
            ticket.startService(now);
            ticketRepository.saveAndFlush(ticket);
            ticketEventRepository.save(new TicketEvent(
                    UUID.randomUUID(), ticket.getId(), TicketStatus.CALLED, TicketStatus.IN_SERVICE, actorId, now, null));

            queue.bumpRevision();
            queueRepository.saveAndFlush(queue);

            eventPublisher.publishEvent(new QueueChangedEvent(queueId, queue.getRevision(), ticket.getOwnerId(), ticket.getStatus().name()));
            return buildTicketResponse(ticket, queue);
        });
    }

    @Override
    public TicketResponse completeTicket(UUID actorId, UUID ticketId) {
        return retryExecutor.execute(() -> {
            LockedTicket locked = lockTicket(ticketId);
            UUID queueId = locked.queue().getId();
            DailyQueue queue = locked.queue();
            Ticket ticket = locked.ticket();

            if (queue.getStatus() == QueueStatus.FINALIZED) {
                throw ApiException.conflict("QUEUE_FINALIZED", "Queue is finalized.");
            }
            if (ticket.getStatus() != TicketStatus.IN_SERVICE) {
                throw ApiException.conflict("INVALID_TRANSITION", "Cannot complete a ticket in status " + ticket.getStatus() + ".");
            }
            requireCounterHolder(actorId, locked.counter());

            Instant now = clock.instant();
            ticket.complete(now);
            ticketRepository.saveAndFlush(ticket);
            ticketEventRepository.save(new TicketEvent(
                    UUID.randomUUID(), ticket.getId(), TicketStatus.IN_SERVICE, TicketStatus.COMPLETED, actorId, now, null));

            queue.bumpRevision();
            queueRepository.saveAndFlush(queue);

            eventPublisher.publishEvent(new QueueChangedEvent(queueId, queue.getRevision(), ticket.getOwnerId(), ticket.getStatus().name()));
            return buildTicketResponse(ticket, queue);
        });
    }

    @Override
    public TicketResponse missTicket(UUID actorId, UUID ticketId, String reason) {
        if (reason == null || reason.isBlank()) {
            throw ApiException.badRequest("MISS_REASON_REQUIRED", "A reason is required to mark a ticket as missed.");
        }
        String trimmedReason = reason.trim();

        return retryExecutor.execute(() -> {
            LockedTicket locked = lockTicket(ticketId);
            UUID queueId = locked.queue().getId();
            DailyQueue queue = locked.queue();
            Ticket ticket = locked.ticket();

            if (queue.getStatus() == QueueStatus.FINALIZED) {
                throw ApiException.conflict("QUEUE_FINALIZED", "Queue is finalized.");
            }
            if (ticket.getStatus() != TicketStatus.CALLED) {
                throw ApiException.conflict("INVALID_TRANSITION", "Cannot mark a ticket missed in status " + ticket.getStatus() + ".");
            }
            requireCounterHolder(actorId, locked.counter());

            Instant now = clock.instant();
            Instant deadline = ticket.getCalledAt().plusSeconds(queue.getGraceSeconds());
            if (now.isBefore(deadline)) {
                throw ApiException.conflict("MISS_TOO_EARLY", "Cannot mark as missed before the grace deadline.");
            }

            ticket.markMissed(now);
            ticketRepository.saveAndFlush(ticket);
            ticketEventRepository.save(new TicketEvent(
                    UUID.randomUUID(), ticket.getId(), TicketStatus.CALLED, TicketStatus.MISSED, actorId, now, trimmedReason));

            queue.bumpRevision();
            queueRepository.saveAndFlush(queue);

            eventPublisher.publishEvent(new QueueChangedEvent(queueId, queue.getRevision(), ticket.getOwnerId(), ticket.getStatus().name()));
            publishAlert(TicketAlertEvent.Kind.MISSED, ticket, queue,
                    configurationService.getService(queue.getServiceId()), locked.counter().name());
            return buildTicketResponse(ticket, queue);
        });
    }

    @Override
    public TicketResponse recallTicket(UUID actorId, UUID ticketId) {
        return retryExecutor.execute(() -> {
            LockedTicket locked = lockTicket(ticketId);
            UUID queueId = locked.queue().getId();
            DailyQueue queue = locked.queue();
            Ticket ticket = locked.ticket();

            ServiceSummary svc = configurationService.getService(queue.getServiceId());
            identityService.requireStaffForDepartment(actorId, svc.departmentId());

            if (ticket.getStatus() != TicketStatus.MISSED) {
                throw ApiException.conflict("INVALID_TRANSITION", "Only a MISSED ticket can be recalled.");
            }
            if (queue.getStatus() != QueueStatus.OPEN) {
                throw ApiException.conflict("QUEUE_NOT_OPEN", "Tickets can only be recalled while queue is OPEN.");
            }
            ZonedDateTime localNow = nowInZone();
            if (!queue.getLocalDate().equals(localNow.toLocalDate())) {
                throw ApiException.conflict("QUEUE_WRONG_DATE", "Tickets can only be recalled on the same local date.");
            }
            if (!isWithinHours(localNow.toLocalTime(), queue.getOpeningTime(), queue.getClosingTime())) {
                throw ApiException.conflict("OUTSIDE_OPERATING_HOURS", "Recalls are only allowed during operating hours.");
            }
            if (ticket.getRecallCount() >= 1) {
                throw ApiException.conflict("RECALL_LIMIT_REACHED", "This ticket has already been recalled once.");
            }
            Optional<Ticket> activeOther = ticketRepository.findActiveByQueueIdAndOwnerId(queueId, ticket.getOwnerId());
            if (activeOther.isPresent()) {
                throw ApiException.conflict(
                        "VISITOR_ALREADY_HAS_ACTIVE_TICKET",
                        "Visitor already has another active ticket in this queue.");
            }

            Instant now = clock.instant();
            ticket.recall(now);
            ticketRepository.saveAndFlush(ticket);
            ticketEventRepository.save(new TicketEvent(
                    UUID.randomUUID(), ticket.getId(), TicketStatus.MISSED, TicketStatus.WAITING, actorId, now, "RECALLED"));

            queue.bumpRevision();
            queueRepository.saveAndFlush(queue);

            eventPublisher.publishEvent(new QueueChangedEvent(queueId, queue.getRevision(), ticket.getOwnerId(), ticket.getStatus().name()));
            alertVisitorsNearTurn(queue, svc);
            return buildTicketResponse(ticket, queue);
        });
    }

    @Override
    public TicketResponse submitFeedback(UUID actorId, UUID ticketId, int rating, String comment) {
        if (rating < 1 || rating > 5) {
            throw ApiException.badRequest("INVALID_RATING", "Rating must be between 1 and 5.");
        }
        return retryExecutor.execute(() -> {
            LockedTicket locked = lockTicket(ticketId);
            UUID queueId = locked.queue().getId();
            DailyQueue queue = locked.queue();
            Ticket ticket = locked.ticket();

            if (!ticket.getOwnerId().equals(actorId)) {
                throw ApiException.forbidden("FORBIDDEN", "Only the ticket owner can submit feedback.");
            }
            if (ticket.getStatus() != TicketStatus.COMPLETED) {
                throw ApiException.conflict("INVALID_TRANSITION", "Feedback is only allowed on COMPLETED tickets.");
            }
            if (feedbackRepository.existsByTicketId(ticketId)) {
                throw ApiException.conflict("FEEDBACK_ALREADY_SUBMITTED", "Feedback has already been submitted for this ticket.");
            }

            String trimmedComment = (comment == null || comment.isBlank()) ? null : comment.trim();
            feedbackRepository.saveAndFlush(new Feedback(
                    UUID.randomUUID(), ticketId, actorId, rating, trimmedComment, clock.instant()));

            return buildTicketResponse(ticket, queue);
        });
    }

    // -------------------------------------------------------------------------
    // Helpers
    // -------------------------------------------------------------------------

    private record LockedTicket(DailyQueue queue, CounterSummary counter, Ticket ticket) {}

    /** Locks queue, then counter, then ticket. Only plain projections run before each lock. */
    private LockedTicket lockTicket(UUID ticketId) {
        UUID queueId = ticketRepository.findQueueIdById(ticketId)
                .orElseThrow(() -> ApiException.notFound("TICKET_NOT_FOUND", "Ticket not found."));
        DailyQueue queue = queueRepository.findByIdForUpdate(queueId)
                .orElseThrow(() -> ApiException.notFound("QUEUE_NOT_FOUND", "Queue not found."));
        // The queue lock is held, so the ticket cannot move to another counter after this read.
        CounterSummary counter = ticketRepository.findCounterIdById(ticketId)
                .map(configurationService::lockCounter)
                .orElse(null);
        Ticket ticket = ticketRepository.findByIdForUpdate(ticketId)
                .orElseThrow(() -> ApiException.notFound("TICKET_NOT_FOUND", "Ticket not found."));
        return new LockedTicket(queue, counter, ticket);
    }

    private void requireCounterHolder(UUID actorId, CounterSummary counter) {
        if (counter == null) {
            throw ApiException.conflict("COUNTER_MISSING", "Ticket is not assigned to a counter.");
        }
        if (!counter.open() || counter.currentOperatorId() == null || !counter.currentOperatorId().equals(actorId)) {
            throw ApiException.forbidden("COUNTER_NOT_HELD", "Only the operator holding this counter can perform this action.");
        }
        // Someone removed from the department may still be recorded as the holder.
        identityService.requireStaffForDepartment(
                actorId, configurationService.getService(counter.serviceId()).departmentId());
    }

    /** Tells the visitors with two or fewer people ahead. Repeats are dropped by the notifications module. */
    private void alertVisitorsNearTurn(DailyQueue queue, ServiceSummary svc) {
        if (queue.getStatus() != QueueStatus.OPEN && queue.getStatus() != QueueStatus.CLOSED) {
            return;
        }
        ticketRepository.findFrontOfLine(queue.getId(), PageRequest.of(0, 3))
                .forEach(t -> publishAlert(TicketAlertEvent.Kind.NEAR_TURN, t, queue, svc, null));
    }

    private void publishAlert(
            TicketAlertEvent.Kind kind, Ticket t, DailyQueue queue, ServiceSummary svc, String counterName) {
        Instant arriveBy = kind == TicketAlertEvent.Kind.CALLED
                ? t.getCalledAt().plusSeconds(queue.getGraceSeconds())
                : null;
        eventPublisher.publishEvent(new TicketAlertEvent(
                kind, t.getId(), t.getOwnerId(), t.getEnteredAt(), t.getCode(), svc.name(),
                counterName, arriveBy, t.getRecallCount()));
    }

    private Optional<UUID> findQueueIdToLockForService(UUID serviceId) {
        LocalDate today = nowInZone().toLocalDate();
        Optional<UUID> todayId = queueRepository.findIdByServiceIdAndLocalDate(serviceId, today);
        if (todayId.isPresent()) {
            return todayId;
        }
        return queueRepository.findByServiceIdOrderByLocalDateDesc(serviceId).stream()
                .filter(q -> q.getStatus() != QueueStatus.FINALIZED)
                .map(DailyQueue::getId)
                .findFirst();
    }

    private Optional<DailyQueue> findTodayOrLatestOpenQueue(UUID serviceId, LocalDate today) {
        Optional<DailyQueue> todayOpt = queueRepository.findByServiceIdAndLocalDate(serviceId, today);
        if (todayOpt.isPresent()) {
            return todayOpt;
        }
        return queueRepository.findByServiceIdOrderByLocalDateDesc(serviceId).stream()
                .filter(q -> q.getStatus() != QueueStatus.FINALIZED)
                .findFirst();
    }

    private QueueSnapshot buildQueueSnapshot(DailyQueue q) {
        long waiting = ticketRepository.countByQueueIdAndStatus(q.getId(), TicketStatus.WAITING);
        long called = ticketRepository.countByQueueIdAndStatus(q.getId(), TicketStatus.CALLED);
        long inService = ticketRepository.countByQueueIdAndStatus(q.getId(), TicketStatus.IN_SERVICE);
        return new QueueSnapshot(
                q.getId(),
                q.getServiceId(),
                q.getLocalDate(),
                q.getStatus(),
                q.getPauseReason(),
                q.getNextNumber(),
                q.issuedCount(),
                q.getDailyCapacity(),
                q.getRevision(),
                q.getOpeningTime(),
                q.getClosingTime(),
                q.getGraceSeconds(),
                q.getDefaultServiceMinutes(),
                waiting,
                called,
                inService,
                q.getOpenedAt(),
                q.getFinalizedAt());
    }

    private DeskCounterView buildDeskCounterView(CounterSummary counter, ServiceSummary svc, DailyQueue queue) {
        String operatorName = counter.currentOperatorId() != null
                ? identityService.getUser(counter.currentOperatorId()).displayName()
                : null;
        Ticket active = ticketRepository.findActiveByCounterId(counter.id()).orElse(null);
        TicketResponse activeView = (active != null && queue != null && active.getQueueId().equals(queue.getId()))
                ? buildTicketResponse(active, queue)
                : (active != null ? buildTicketResponse(active, queueRepository.findById(active.getQueueId()).orElseThrow()) : null);
        long waiting = queue != null ? ticketRepository.countByQueueIdAndStatus(queue.getId(), TicketStatus.WAITING) : 0L;
        List<TicketResponse> missed = queue != null
                ? ticketRepository.findByQueueIdAndStatusOrderByUpdatedAtDesc(queue.getId(), TicketStatus.MISSED).stream()
                        .map(t -> buildTicketResponse(t, queue))
                        .toList()
                : List.of();
        return new DeskCounterView(
                counter.id(),
                svc.id(),
                svc.name(),
                svc.departmentName(),
                counter.name(),
                counter.open(),
                counter.currentOperatorId(),
                operatorName,
                queue != null ? queue.getId() : null,
                queue != null ? queue.getStatus() : null,
                queue != null ? queue.getRevision() : 0L,
                waiting,
                activeView,
                missed);
    }

    private TicketResponse buildTicketResponse(Ticket t, DailyQueue q) {
        ServiceSummary svc = configurationService.getService(q.getServiceId());
        String counterName = t.getCounterId() != null ? configurationService.getCounter(t.getCounterId()).name() : null;
        Instant missDeadline = t.getCalledAt() != null ? t.getCalledAt().plusSeconds(q.getGraceSeconds()) : null;

        Long peopleAhead = null;
        BigDecimal estMinutes = null;
        String estLabel = null;
        if (t.getStatus() == TicketStatus.WAITING) {
            peopleAhead = ticketRepository.countAheadInQueue(q.getId(), t.getEnteredAt(), t.getNumber());
            List<CounterSummary> openCounters = configurationService.listOpenCountersForService(q.getServiceId());
            int busyCount = countBusyOpenCounters(q.getId(), openCounters);
            BigDecimal mean = computeServiceMean(q.getServiceId(), q.getDefaultServiceMinutes());
            WaitEstimateCalculator.EstimateResult est = WaitEstimateCalculator.estimate(
                    mean, openCounters.size(), busyCount, peopleAhead, q.getStatus() == QueueStatus.PAUSED);
            if (est != null) {
                estMinutes = est.exactMinutes();
                estLabel = est.label();
            }
        }

        Optional<Feedback> fb = feedbackRepository.findByTicketId(t.getId());

        return new TicketResponse(
                t.getId(),
                q.getId(),
                svc.id(),
                svc.name(),
                svc.departmentName(),
                q.getLocalDate(),
                t.getNumber(),
                t.getCode(),
                t.getStatus(),
                t.getEnteredAt(),
                t.getCounterId(),
                counterName,
                t.getCalledAt(),
                t.getStartedAt(),
                t.getEndedAt(),
                missDeadline,
                t.getRecallCount(),
                q.getRevision(),
                q.getStatus(),
                peopleAhead,
                estMinutes,
                estLabel,
                fb.map(Feedback::getRating).orElse(null),
                fb.map(Feedback::getComment).orElse(null),
                clock.instant());
    }

    private BigDecimal computeServiceMean(UUID serviceId, int defaultServiceMinutes) {
        List<Duration> durations = ticketRepository.findRecentCompletedForService(serviceId, PageRequest.of(0, 20)).stream()
                .map(t -> Duration.between(t.getStartedAt(), t.getEndedAt()))
                .toList();
        return WaitEstimateCalculator.computeMeanMinutes(durations, defaultServiceMinutes);
    }

    private int countBusyOpenCounters(UUID queueId, List<CounterSummary> openCounters) {
        if (openCounters.isEmpty()) {
            return 0;
        }
        List<UUID> openIds = openCounters.stream().map(CounterSummary::id).toList();
        return ticketRepository.findActiveByQueueIdAndCounterIdIn(queueId, openIds).size();
    }

    private ZonedDateTime nowInZone() {
        return ZonedDateTime.ofInstant(clock.instant(), zoneId);
    }

    static boolean isWithinHours(LocalTime nowTime, LocalTime openingTime, LocalTime closingTime) {
        return !nowTime.isBefore(openingTime) && nowTime.isBefore(closingTime);
    }

    static String formatCode(String prefix, int number) {
        return prefix + "-" + String.format("%03d", number);
    }
}
