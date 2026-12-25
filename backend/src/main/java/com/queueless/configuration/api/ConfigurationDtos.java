package com.queueless.configuration.api;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.time.LocalTime;
import java.util.UUID;

public final class ConfigurationDtos {

    private ConfigurationDtos() {}

    public record CreateServiceRequest(
            @NotNull UUID departmentId,
            @NotBlank @Size(max = 160) String name,
            @NotBlank @Pattern(regexp = "^[A-Za-z0-9]{1,10}$") String prefix,
            @NotNull LocalTime openingTime,
            @NotNull LocalTime closingTime,
            @Min(1) @Max(10000) int dailyCapacity,
            @Min(1) @Max(3600) int graceSeconds,
            @Min(1) @Max(120) int defaultServiceMinutes) {}

    public record UpdateServiceRequest(
            @Size(max = 160) String name,
            LocalTime openingTime,
            LocalTime closingTime,
            @Min(1) @Max(10000) Integer dailyCapacity,
            @Min(1) @Max(3600) Integer graceSeconds,
            @Min(1) @Max(120) Integer defaultServiceMinutes) {}

    public record CreateCounterRequest(
            @NotNull UUID serviceId,
            @NotBlank @Size(max = 80) String name) {}

    public record CounterView(
            UUID id,
            UUID serviceId,
            String name,
            boolean open,
            UUID currentOperatorId) {}
}
