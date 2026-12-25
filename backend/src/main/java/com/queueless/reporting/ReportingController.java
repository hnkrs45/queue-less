package com.queueless.reporting;

import com.queueless.common.security.CurrentUser;
import com.queueless.reporting.ReportingService.ReportResponse;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1")
public class ReportingController {

    private final ReportingService reportingService;
    private final CurrentUser currentUser;

    public ReportingController(ReportingService reportingService, CurrentUser currentUser) {
        this.reportingService = reportingService;
        this.currentUser = currentUser;
    }

    @GetMapping("/reports")
    public ReportResponse getReports(
            @RequestParam UUID serviceId,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @RequestParam(required = false) UUID counterId) {
        return reportingService.generateReport(currentUser.requireUserId(), serviceId, from, to, counterId);
    }
}
