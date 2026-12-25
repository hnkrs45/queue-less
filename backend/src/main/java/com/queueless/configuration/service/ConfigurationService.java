package com.queueless.configuration.service;

import java.time.LocalTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Public service interface for the configuration module.
 * Other modules MUST depend on this interface, never configuration repositories.
 */
public interface ConfigurationService {

    ServiceSummary getService(UUID serviceId);

    List<ServiceSummary> listServices();

    CounterSummary getCounter(UUID counterId);

    /**
     * Plain projection query returning only the service ID for a counter
     * so ticketing can lock daily_queues BEFORE loading any Counter entity.
     */
    UUID getServiceIdForCounter(UUID counterId);

    List<CounterSummary> listCountersForService(UUID serviceId);

    List<CounterSummary> listOpenCountersForService(UUID serviceId);

    List<CounterSummary> listCountersForDepartment(UUID departmentId);

    CounterSummary lockCounter(UUID counterId);

    CounterSummary saveCounterState(UUID counterId, boolean open, UUID operatorId);

    Optional<CounterSummary> findOpenCounterByOperator(UUID operatorId);

    record ServiceSummary(
            UUID id,
            UUID departmentId,
            String departmentName,
            String name,
            String prefix,
            LocalTime openingTime,
            LocalTime closingTime,
            int dailyCapacity,
            int graceSeconds,
            int defaultServiceMinutes) {}

    record CounterSummary(
            UUID id,
            UUID serviceId,
            String name,
            boolean open,
            UUID currentOperatorId) {}
}
