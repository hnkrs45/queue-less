package com.queueless.notifications.alerts;

import com.queueless.identity.service.IdentityService;
import com.queueless.notifications.alerts.AlertSender.Message;
import com.queueless.notifications.alerts.AlertSender.Result;
import com.queueless.notifications.alerts.WebPushSender.Subscription;
import com.queueless.ticketing.service.TicketAlertEvent;
import jakarta.annotation.PreDestroy;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

import static com.queueless.notifications.alerts.AlertService.bytes;
import static com.queueless.notifications.alerts.AlertService.ts;
import static com.queueless.notifications.alerts.AlertService.uuid;

/**
 * Sends stored alerts on a background thread, so a slow provider never slows the desk.
 * It wakes after a commit, at startup and for a due retry. It does not poll, to spare the
 * free database quota. A crash between sending and saving can repeat an alert, never lose one.
 */
@Component
public class AlertDispatcher {

    static final int MAX_ATTEMPTS = 3;
    /** "It is your turn" is misleading once it is this old. */
    static final Duration MAX_AGE = Duration.ofMinutes(10);
    private static final int BATCH = 20;

    private static final Logger log = LoggerFactory.getLogger(AlertDispatcher.class);

    private record Pending(byte[] id, UUID ticketId, UUID userId, String channel, String title, String body,
                           int attempts, Instant createdAt) {}

    private final JdbcTemplate jdbc;
    private final IdentityService identityService;
    private final EmailAlertSender emailSender;
    private final WebPushSender pushSender;
    private final Clock clock;
    private final String publicAppUrl;
    private final AtomicBoolean queued = new AtomicBoolean();
    private final ScheduledExecutorService worker = Executors.newSingleThreadScheduledExecutor(
            Thread.ofPlatform().daemon().name("alert-dispatcher").factory());
    // Four at a time: each sender briefly needs one of the few database connections.
    private final ExecutorService senders = Executors.newFixedThreadPool(
            4, Thread.ofPlatform().daemon().name("alert-sender-", 0).factory());

    public AlertDispatcher(
            JdbcTemplate jdbc,
            IdentityService identityService,
            EmailAlertSender emailSender,
            WebPushSender pushSender,
            Clock clock,
            @Value("${app.public-app-url}") String publicAppUrl) {
        this.jdbc = jdbc;
        this.identityService = identityService;
        this.emailSender = emailSender;
        this.pushSender = pushSender;
        this.clock = clock;
        this.publicAppUrl = publicAppUrl.replaceAll("/+$", "");
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onCommitted(TicketAlertEvent event) {
        wake();
    }

    @EventListener(ApplicationReadyEvent.class)
    public void onStartup() {
        wake();
    }

    private void wake() {
        if ((emailSender.isConfigured() || pushSender.isConfigured()) && queued.compareAndSet(false, true)) {
            worker.execute(() -> {
                queued.set(false);
                runSafely();
            });
        }
    }

    private void runSafely() {
        try {
            sendDue();
        } catch (RuntimeException ex) {
            log.warn("Alert dispatch stopped: {}. It resumes with the next alert.", ex.getClass().getSimpleName());
        }
    }

    void sendDue() {
        List<Pending> batch;
        do {
            batch = jdbc.query("""
                    SELECT id, ticket_id, user_id, channel, title, body, attempts, created_at FROM alert_outbox
                    WHERE status = 'PENDING' AND next_attempt_at <= ? ORDER BY next_attempt_at LIMIT
                    """ + " " + BATCH, (rs, n) -> new Pending(
                    rs.getBytes("id"), uuid(rs.getBytes("ticket_id")), uuid(rs.getBytes("user_id")),
                    rs.getString("channel"), rs.getString("title"), rs.getString("body"),
                    rs.getInt("attempts"), rs.getTimestamp("created_at").toInstant()), ts(clock.instant()));

            // Send side by side, then record one by one: only this thread uses a database connection to record.
            List<Future<Result>> results = batch.stream().map(p -> senders.submit(() -> deliver(p))).toList();
            for (int i = 0; i < batch.size(); i++) {
                record(batch.get(i), await(results.get(i)));
            }
        } while (batch.size() == BATCH);
    }

    private static Result await(Future<Result> result) {
        try {
            return result.get();
        } catch (ExecutionException ex) {
            log.warn("Alert failed: {}", ex.getCause().getClass().getSimpleName());
            return Result.RETRY;
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Interrupted", ex);
        }
    }

    /** Returns null when the alert is too old to be useful. */
    private Result deliver(Pending p) {
        if (p.createdAt().plus(MAX_AGE).isBefore(clock.instant())) {
            return null;
        }
        Message message = new Message(p.title(), p.body(), publicAppUrl + "/tickets/" + p.ticketId());
        if ("EMAIL".equals(p.channel())) {
            return emailSender.isConfigured()
                    ? emailSender.send(identityService.getUser(p.userId()).email(), message)
                    : Result.REJECTED;
        }
        return pushSender.isConfigured() ? deliverToDevices(p.userId(), message) : Result.REJECTED;
    }

    /** Counts as sent once any of the visitor's devices has it, so a retry never repeats it on the others. */
    private Result deliverToDevices(UUID userId, Message message) {
        List<Subscription> devices = jdbc.query(
                "SELECT endpoint, p256dh, auth_secret FROM push_subscriptions WHERE user_id = ?",
                (rs, n) -> new Subscription(rs.getString(1), rs.getString(2), rs.getString(3)), bytes(userId));
        boolean sent = false;
        boolean retry = false;
        for (Subscription device : devices) {
            Result result = pushSender.send(device, message);
            sent |= result == Result.SENT;
            retry |= result == Result.RETRY;
            if (result == Result.GONE) {
                jdbc.update("DELETE FROM push_subscriptions WHERE endpoint_hash = ?", AlertService.hash(device.endpoint()));
            }
        }
        return sent ? Result.SENT : retry ? Result.RETRY : Result.REJECTED;
    }

    private void record(Pending p, Result result) {
        Instant now = clock.instant();
        int attempts = p.attempts() + 1;
        if (result == Result.RETRY && attempts < MAX_ATTEMPTS) {
            Duration delay = Duration.ofSeconds(attempts * 5L);
            jdbc.update("UPDATE alert_outbox SET attempts = ?, next_attempt_at = ? WHERE id = ? AND status = 'PENDING'",
                    attempts, ts(now.plus(delay)), p.id());
            worker.schedule(this::runSafely, delay.toMillis() + 100, TimeUnit.MILLISECONDS);
            return;
        }
        String status = result == null ? "EXPIRED" : result == Result.SENT ? "SENT" : "FAILED";
        jdbc.update("UPDATE alert_outbox SET status = ?, attempts = ?, finished_at = ? WHERE id = ?",
                status, attempts, ts(now), p.id());
    }

    @PreDestroy
    void stop() {
        worker.shutdownNow();
        senders.shutdownNow();
    }
}
