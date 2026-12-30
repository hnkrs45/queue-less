package com.queueless.notifications.alerts;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import tools.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.List;
import java.util.Map;

/**
 * Email through Brevo's HTTPS API. HTTPS rather than SMTP because free hosts such as Render
 * block outgoing SMTP ports. Off while the API key or the sender address is blank.
 */
@Component
public class BrevoEmailSender implements EmailAlertSender {

    private static final Logger log = LoggerFactory.getLogger(BrevoEmailSender.class);

    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();
    private final ObjectMapper objectMapper;
    private final String apiKey;
    private final URI apiUrl;
    private final String fromAddress;
    private final String fromName;

    public BrevoEmailSender(
            ObjectMapper objectMapper,
            @Value("${app.alerts.email.brevo-api-key:}") String apiKey,
            @Value("${app.alerts.email.brevo-api-url:https://api.brevo.com/v3/smtp/email}") String apiUrl,
            @Value("${app.alerts.email.from-address:}") String fromAddress,
            @Value("${app.alerts.email.from-name:QueueLess}") String fromName) {
        this.objectMapper = objectMapper;
        this.apiKey = apiKey.trim();
        this.apiUrl = URI.create(apiUrl.trim());
        this.fromAddress = fromAddress.trim();
        this.fromName = fromName.trim();
    }

    @Override
    public boolean isConfigured() {
        return !apiKey.isEmpty() && !fromAddress.isEmpty();
    }

    @Override
    public Result send(String recipient, Message message) {
        String text = message.url() == null ? message.body() : message.body() + "\n\n" + message.url();
        String payload = objectMapper.writeValueAsString(Map.of(
                "sender", Map.of("name", fromName, "email", fromAddress),
                "to", List.of(Map.of("email", recipient)),
                "subject", message.title(),
                "textContent", text));
        HttpRequest request = HttpRequest.newBuilder(apiUrl)
                .timeout(Duration.ofSeconds(10))
                .header("api-key", apiKey)
                .header("Content-Type", "application/json")
                .header("Accept", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(payload))
                .build();
        try {
            int status = http.send(request, HttpResponse.BodyHandlers.discarding()).statusCode();
            if (status / 100 == 2) {
                return Result.SENT;
            }
            // Status only: provider error bodies can repeat the recipient's address.
            log.warn("Email provider answered {}", status);
            return status == 429 || status >= 500 ? Result.RETRY : Result.REJECTED;
        } catch (IOException ex) {
            log.warn("Email provider unreachable: {}", ex.getClass().getSimpleName());
            return Result.RETRY;
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            return Result.RETRY;
        }
    }
}
