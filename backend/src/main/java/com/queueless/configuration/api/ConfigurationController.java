package com.queueless.configuration.api;

import com.queueless.common.security.CurrentUser;
import com.queueless.configuration.api.ConfigurationDtos.CounterView;
import com.queueless.configuration.api.ConfigurationDtos.CreateCounterRequest;
import com.queueless.configuration.api.ConfigurationDtos.CreateServiceRequest;
import com.queueless.configuration.api.ConfigurationDtos.UpdateServiceRequest;
import com.queueless.configuration.service.ConfigurationService;
import com.queueless.configuration.service.ConfigurationServiceImpl;
import com.queueless.configuration.service.QrCodeService;
import jakarta.validation.Valid;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1")
public class ConfigurationController {

    private final ConfigurationServiceImpl configServiceImpl;
    private final ConfigurationService configService;
    private final QrCodeService qrCodeService;
    private final CurrentUser currentUser;

    public ConfigurationController(
            ConfigurationServiceImpl configServiceImpl,
            ConfigurationService configService,
            QrCodeService qrCodeService,
            CurrentUser currentUser) {
        this.configServiceImpl = configServiceImpl;
        this.configService = configService;
        this.qrCodeService = qrCodeService;
        this.currentUser = currentUser;
    }

    @GetMapping("/services")
    public List<ConfigurationService.ServiceSummary> listServices() {
        return configService.listServices();
    }

    @PostMapping("/services")
    public ResponseEntity<ConfigurationService.ServiceSummary> createService(
            @Valid @RequestBody CreateServiceRequest req) {
        UUID actorId = currentUser.requireUserId();
        ConfigurationService.ServiceSummary created = configServiceImpl.createService(
                actorId,
                req.departmentId(),
                req.name(),
                req.prefix(),
                req.openingTime(),
                req.closingTime(),
                req.dailyCapacity(),
                req.graceSeconds(),
                req.defaultServiceMinutes());
        return ResponseEntity.status(HttpStatus.CREATED).body(created);
    }

    @PatchMapping("/services/{id}")
    public ConfigurationService.ServiceSummary updateService(
            @PathVariable UUID id,
            @Valid @RequestBody UpdateServiceRequest req) {
        UUID actorId = currentUser.requireUserId();
        return configServiceImpl.updateService(
                actorId,
                id,
                req.name(),
                req.openingTime(),
                req.closingTime(),
                req.dailyCapacity() != null ? req.dailyCapacity() : 0,
                req.graceSeconds() != null ? req.graceSeconds() : 0,
                req.defaultServiceMinutes() != null ? req.defaultServiceMinutes() : 0);
    }

    @PostMapping("/counters")
    public ResponseEntity<CounterView> createCounter(@Valid @RequestBody CreateCounterRequest req) {
        UUID actorId = currentUser.requireUserId();
        ConfigurationService.CounterSummary c = configServiceImpl.createCounter(actorId, req.serviceId(), req.name());
        return ResponseEntity.status(HttpStatus.CREATED).body(toView(c));
    }

    @GetMapping(value = "/services/{id}/qr", produces = MediaType.IMAGE_PNG_VALUE)
    public ResponseEntity<byte[]> serviceQr(
            @PathVariable UUID id,
            @RequestParam(defaultValue = "320") int size) {
        byte[] png = qrCodeService.generateServiceQrPng(id, size);
        return ResponseEntity.ok()
                .contentType(MediaType.IMAGE_PNG)
                .cacheControl(CacheControl.noCache())
                .body(png);
    }

    private static CounterView toView(ConfigurationService.CounterSummary c) {
        return new CounterView(c.id(), c.serviceId(), c.name(), c.open(), c.currentOperatorId());
    }
}
