package com.queueless.configuration.service;

import com.queueless.common.error.ApiException;
import com.queueless.configuration.domain.Counter;
import com.queueless.configuration.domain.QueueServiceEntity;
import com.queueless.configuration.repo.CounterRepository;
import com.queueless.configuration.repo.QueueServiceRepository;
import com.queueless.identity.service.IdentityService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalTime;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;

@Service
public class ConfigurationServiceImpl implements ConfigurationService {

    private final QueueServiceRepository serviceRepository;
    private final CounterRepository counterRepository;
    private final IdentityService identityService;
    private final Clock clock;

    public ConfigurationServiceImpl(
            QueueServiceRepository serviceRepository,
            CounterRepository counterRepository,
            IdentityService identityService,
            Clock clock) {
        this.serviceRepository = serviceRepository;
        this.counterRepository = counterRepository;
        this.identityService = identityService;
        this.clock = clock;
    }

    @Transactional
    public ServiceSummary createService(
            UUID actorId,
            UUID departmentId,
            String name,
            String prefix,
            LocalTime openingTime,
            LocalTime closingTime,
            int dailyCapacity,
            int graceSeconds,
            int defaultServiceMinutes) {
        identityService.requireAdminForDepartment(actorId, departmentId);
        validateHoursAndConfig(openingTime, closingTime, dailyCapacity, graceSeconds, defaultServiceMinutes);

        QueueServiceEntity entity = new QueueServiceEntity(
                UUID.randomUUID(),
                departmentId,
                name.trim(),
                prefix.trim().toUpperCase(Locale.ROOT),
                openingTime,
                closingTime,
                dailyCapacity,
                graceSeconds,
                defaultServiceMinutes,
                clock.instant());
        serviceRepository.save(entity);
        return toSummary(entity);
    }

    @Transactional
    public ServiceSummary updateService(
            UUID actorId,
            UUID serviceId,
            String name,
            LocalTime openingTime,
            LocalTime closingTime,
            int dailyCapacity,
            int graceSeconds,
            int defaultServiceMinutes) {
        QueueServiceEntity entity = serviceRepository.findById(serviceId)
                .orElseThrow(() -> ApiException.notFound("SERVICE_NOT_FOUND", "Service not found."));
        identityService.requireAdminForDepartment(actorId, entity.getDepartmentId());

        LocalTime newOpen = openingTime != null ? openingTime : entity.getOpeningTime();
        LocalTime newClose = closingTime != null ? closingTime : entity.getClosingTime();
        int newCap = dailyCapacity > 0 ? dailyCapacity : entity.getDailyCapacity();
        int newGrace = graceSeconds > 0 ? graceSeconds : entity.getGraceSeconds();
        int newDefaultMin = defaultServiceMinutes > 0 ? defaultServiceMinutes : entity.getDefaultServiceMinutes();
        String newName = (name != null && !name.isBlank()) ? name.trim() : entity.getName();

        validateHoursAndConfig(newOpen, newClose, newCap, newGrace, newDefaultMin);
        entity.updateConfig(newName, newOpen, newClose, newCap, newGrace, newDefaultMin, clock.instant());
        serviceRepository.save(entity);
        return toSummary(entity);
    }

    @Transactional
    public CounterSummary createCounter(UUID actorId, UUID serviceId, String name) {
        QueueServiceEntity svc = serviceRepository.findById(serviceId)
                .orElseThrow(() -> ApiException.notFound("SERVICE_NOT_FOUND", "Service not found."));
        identityService.requireAdminForDepartment(actorId, svc.getDepartmentId());
        Counter counter = new Counter(UUID.randomUUID(), serviceId, name.trim(), false, null, clock.instant());
        counterRepository.save(counter);
        return toCounterSummary(counter);
    }

    @Override
    @Transactional(readOnly = true)
    public ServiceSummary getService(UUID serviceId) {
        QueueServiceEntity entity = serviceRepository.findById(serviceId)
                .orElseThrow(() -> ApiException.notFound("SERVICE_NOT_FOUND", "Service not found."));
        return toSummary(entity);
    }

    @Override
    @Transactional(readOnly = true)
    public List<ServiceSummary> listServices() {
        return serviceRepository.findAll().stream()
                .map(this::toSummary)
                .toList();
    }

    @Override
    @Transactional(readOnly = true)
    public CounterSummary getCounter(UUID counterId) {
        Counter c = counterRepository.findById(counterId)
                .orElseThrow(() -> ApiException.notFound("COUNTER_NOT_FOUND", "Counter not found."));
        return toCounterSummary(c);
    }

    @Override
    @Transactional(readOnly = true)
    public UUID getServiceIdForCounter(UUID counterId) {
        return counterRepository.findServiceIdById(counterId)
                .orElseThrow(() -> ApiException.notFound("COUNTER_NOT_FOUND", "Counter not found."));
    }

    @Override
    @Transactional(readOnly = true)
    public List<CounterSummary> listCountersForService(UUID serviceId) {
        return counterRepository.findByServiceIdOrderByNameAsc(serviceId).stream()
                .map(this::toCounterSummary)
                .toList();
    }

    @Override
    @Transactional(readOnly = true)
    public List<CounterSummary> listOpenCountersForService(UUID serviceId) {
        return counterRepository.findByServiceIdAndOpenTrueOrderByNameAsc(serviceId).stream()
                .map(this::toCounterSummary)
                .toList();
    }

    @Override
    @Transactional(readOnly = true)
    public List<CounterSummary> listCountersForDepartment(UUID departmentId) {
        List<UUID> serviceIds = serviceRepository.findByDepartmentIdOrderByNameAsc(departmentId).stream()
                .map(QueueServiceEntity::getId)
                .toList();
        if (serviceIds.isEmpty()) {
            return List.of();
        }
        return counterRepository.findByServiceIdInOrderByNameAsc(serviceIds).stream()
                .map(this::toCounterSummary)
                .toList();
    }

    @Override
    public CounterSummary lockCounter(UUID counterId) {
        Counter c = counterRepository.findByIdForUpdate(counterId)
                .orElseThrow(() -> ApiException.notFound("COUNTER_NOT_FOUND", "Counter not found."));
        return toCounterSummary(c);
    }

    @Override
    public CounterSummary saveCounterState(UUID counterId, boolean open, UUID operatorId) {
        Counter c = counterRepository.findByIdForUpdate(counterId)
                .orElseThrow(() -> ApiException.notFound("COUNTER_NOT_FOUND", "Counter not found."));
        c.setOpen(open, clock.instant());
        c.setCurrentOperatorId(operatorId, clock.instant());
        counterRepository.saveAndFlush(c);
        return toCounterSummary(c);
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<CounterSummary> findOpenCounterByOperator(UUID operatorId) {
        return counterRepository.findByCurrentOperatorIdAndOpenTrue(operatorId)
                .map(this::toCounterSummary);
    }

    private void validateHoursAndConfig(
            LocalTime openingTime,
            LocalTime closingTime,
            int dailyCapacity,
            int graceSeconds,
            int defaultServiceMinutes) {
        if (openingTime == null || closingTime == null || !openingTime.isBefore(closingTime)) {
            throw ApiException.badRequest("INVALID_HOURS", "Opening time must be before closing time (hours cannot cross midnight).");
        }
        if (dailyCapacity < 1 || dailyCapacity > 10000) {
            throw ApiException.badRequest("INVALID_CAPACITY", "Daily capacity must be between 1 and 10000.");
        }
        if (graceSeconds < 1 || graceSeconds > 3600) {
            throw ApiException.badRequest("INVALID_GRACE_SECONDS", "Grace period must be between 1 and 3600 seconds.");
        }
        if (defaultServiceMinutes < 1 || defaultServiceMinutes > 120) {
            throw ApiException.badRequest("INVALID_SERVICE_MINUTES", "Default service minutes must be between 1 and 120.");
        }
    }

    private ServiceSummary toSummary(QueueServiceEntity e) {
        String deptName = identityService.getDepartment(e.getDepartmentId()).name();
        return new ServiceSummary(
                e.getId(),
                e.getDepartmentId(),
                deptName,
                e.getName(),
                e.getPrefix(),
                e.getOpeningTime(),
                e.getClosingTime(),
                e.getDailyCapacity(),
                e.getGraceSeconds(),
                e.getDefaultServiceMinutes());
    }

    private CounterSummary toCounterSummary(Counter c) {
        return new CounterSummary(c.getId(), c.getServiceId(), c.getName(), c.isOpen(), c.getCurrentOperatorId());
    }
}
