package com.queueless.notifications.alerts;

import com.queueless.common.security.CurrentUser;
import com.queueless.notifications.alerts.AlertService.AlertSettings;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/me/alerts")
public class AlertController {

    public record UpdateAlertsRequest(@NotNull Boolean emailEnabled) {}

    public record ConfirmCodeRequest(@NotNull @Pattern(regexp = "[0-9]{6}", message = "must be 6 digits") String code) {}

    public record PushKeys(@NotBlank @Size(max = 120) String p256dh, @NotBlank @Size(max = 40) String auth) {}

    public record AddDeviceRequest(@NotBlank @Size(max = 1000) String endpoint, @NotNull @Valid PushKeys keys) {}

    public record RemoveDeviceRequest(@NotBlank @Size(max = 1000) String endpoint) {}

    private final AlertService alertService;
    private final CurrentUser currentUser;

    public AlertController(AlertService alertService, CurrentUser currentUser) {
        this.alertService = alertService;
        this.currentUser = currentUser;
    }

    @GetMapping
    public AlertSettings get() {
        return alertService.getSettings(currentUser.requireUserId());
    }

    @PatchMapping
    public AlertSettings update(@Valid @RequestBody UpdateAlertsRequest request) {
        return alertService.setEmailEnabled(currentUser.requireUserId(), request.emailEnabled());
    }

    @PostMapping("/email/code")
    public ResponseEntity<Void> sendCode() {
        alertService.sendEmailCode(currentUser.requireUserId());
        return ResponseEntity.accepted().build();
    }

    @PostMapping("/email/confirm")
    public AlertSettings confirm(@Valid @RequestBody ConfirmCodeRequest request) {
        return alertService.confirmEmailCode(currentUser.requireUserId(), request.code());
    }

    @PostMapping("/push")
    public AlertSettings addDevice(@Valid @RequestBody AddDeviceRequest request) {
        return alertService.addPushDevice(currentUser.requireUserId(),
                request.endpoint(), request.keys().p256dh(), request.keys().auth());
    }

    @PostMapping("/push/remove")
    public AlertSettings removeDevice(@Valid @RequestBody RemoveDeviceRequest request) {
        return alertService.removePushDevice(currentUser.requireUserId(), request.endpoint());
    }
}
