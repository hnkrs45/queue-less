package com.queueless.notifications.alerts;

import com.queueless.common.error.ApiException;
import com.queueless.identity.service.IdentityService;
import com.queueless.notifications.alerts.AlertSender.Message;
import com.queueless.notifications.alerts.AlertSender.Result;
import com.queueless.ticketing.service.TicketAlertEvent;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.event.EventListener;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.HexFormat;
import java.util.List;
import java.util.UUID;

/** Each visitor's alert choices, and the outbox of alerts waiting to be sent. */
@Service
public class AlertService {

    static final int MAX_CODES_PER_DAY = 5;
    static final int MAX_CODE_ATTEMPTS = 5;
    static final int MAX_DEVICES = 5;
    static final Duration CODE_LIFETIME = Duration.ofMinutes(10);
    static final Duration CODE_COOLDOWN = Duration.ofSeconds(60);

    public record AlertSettings(
            boolean emailAvailable,
            String email,
            boolean emailVerified,
            boolean emailEnabled,
            boolean pushAvailable,
            String pushPublicKey,
            int pushDevices) {}

    private record SettingsRow(
            boolean enabled, Instant verifiedAt, String codeHash, Instant codeExpiresAt,
            int codeAttempts, Instant codeSentAt, LocalDate sentOn, int sentCount) {}

    private final JdbcTemplate jdbc;
    private final IdentityService identityService;
    private final EmailAlertSender emailSender;
    private final WebPushSender pushSender;
    private final PushEndpointPolicy endpointPolicy;
    private final TransactionTemplate transaction;
    private final Clock clock;
    private final ZoneId zone;
    private final SecureRandom random = new SecureRandom();

    public AlertService(
            JdbcTemplate jdbc,
            IdentityService identityService,
            EmailAlertSender emailSender,
            WebPushSender pushSender,
            PushEndpointPolicy endpointPolicy,
            PlatformTransactionManager transactionManager,
            Clock clock,
            @Value("${app.timezone:Asia/Kolkata}") String timezone) {
        this.jdbc = jdbc;
        this.identityService = identityService;
        this.emailSender = emailSender;
        this.pushSender = pushSender;
        this.endpointPolicy = endpointPolicy;
        this.transaction = new TransactionTemplate(transactionManager);
        this.clock = clock;
        this.zone = ZoneId.of(timezone);
    }

    // ---- Choices -----------------------------------------------------------

    @Transactional(readOnly = true)
    public AlertSettings getSettings(UUID userId) {
        List<SettingsRow> rows = readRows(userId, "");
        SettingsRow row = rows.isEmpty() ? null : rows.getFirst();
        Integer devices = jdbc.queryForObject(
                "SELECT COUNT(*) FROM push_subscriptions WHERE user_id = ?", Integer.class, bytes(userId));
        return new AlertSettings(
                emailSender.isConfigured(),
                identityService.getUser(userId).email(),
                row != null && row.verifiedAt() != null,
                row != null && row.enabled(),
                pushSender.isConfigured(),
                pushSender.publicKey(),
                devices == null ? 0 : devices);
    }

    /**
     * Anyone can register with someone else's address, so alerts stay off until the owner
     * of the inbox types back a code. Not transactional: no connection is held while sending.
     */
    public void sendEmailCode(UUID userId) {
        requireEmail();
        String email = identityService.getUser(userId).email();
        String code = "%06d".formatted(random.nextInt(1_000_000));

        transaction.executeWithoutResult(tx -> {
            SettingsRow row = lockRow(userId);
            Instant now = clock.instant();
            LocalDate today = now.atZone(zone).toLocalDate();
            int sentToday = today.equals(row.sentOn()) ? row.sentCount() : 0;
            if (row.codeSentAt() != null && now.isBefore(row.codeSentAt().plus(CODE_COOLDOWN))) {
                throw tooMany("CODE_COOLDOWN", "A code was just sent. Wait a minute before asking for another.");
            }
            if (sentToday >= MAX_CODES_PER_DAY) {
                throw tooMany("CODE_LIMIT", "No more codes can be sent today. Try again tomorrow.");
            }
            jdbc.update("""
                    UPDATE alert_settings SET code_hash = ?, code_expires_at = ?, code_attempts = 0,
                           code_sent_at = ?, codes_sent_on = ?, codes_sent_count = ? WHERE user_id = ?
                    """, hash(userId + ":" + code), ts(now.plus(CODE_LIFETIME)), ts(now), today, sentToday + 1, bytes(userId));
        });

        Result result = emailSender.send(email, new Message(
                "Your QueueLess code is " + code,
                "Enter " + code + " in QueueLess to get queue alerts at this address. It works for 10 minutes.\n\n"
                        + "If you did not ask for this, ignore this email and nothing more will be sent.",
                null));
        if (result != Result.SENT) {
            throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "EMAIL_NOT_SENT",
                    "The email could not be sent. Try again in a minute.");
        }
    }

    public AlertSettings confirmEmailCode(UUID userId, String code) {
        // The failed attempt must be saved, so the error is raised after the transaction commits.
        ApiException error = transaction.execute(tx -> {
            SettingsRow row = lockRow(userId);
            Instant now = clock.instant();
            if (row.codeHash() == null || !now.isBefore(row.codeExpiresAt()) || row.codeAttempts() >= MAX_CODE_ATTEMPTS) {
                return ApiException.conflict("CODE_EXPIRED", "This code no longer works. Ask for a new one.");
            }
            boolean matches = MessageDigest.isEqual(
                    row.codeHash().getBytes(StandardCharsets.US_ASCII),
                    hash(userId + ":" + code).getBytes(StandardCharsets.US_ASCII));
            if (!matches) {
                jdbc.update("UPDATE alert_settings SET code_attempts = code_attempts + 1 WHERE user_id = ?", bytes(userId));
                return ApiException.badRequest("CODE_WRONG", "That code is not right. Check the email and try again.");
            }
            jdbc.update("""
                    UPDATE alert_settings SET email_enabled = TRUE, email_verified_at = ?,
                           code_hash = NULL, code_expires_at = NULL, code_attempts = 0 WHERE user_id = ?
                    """, ts(now), bytes(userId));
            return null;
        });
        if (error != null) {
            throw error;
        }
        return getSettings(userId);
    }

    public AlertSettings setEmailEnabled(UUID userId, boolean enabled) {
        transaction.executeWithoutResult(tx -> {
            SettingsRow row = lockRow(userId);
            if (enabled && row.verifiedAt() == null) {
                throw ApiException.conflict("EMAIL_NOT_VERIFIED", "Confirm your email address first.");
            }
            jdbc.update("UPDATE alert_settings SET email_enabled = ? WHERE user_id = ?", enabled, bytes(userId));
        });
        return getSettings(userId);
    }

    public AlertSettings addPushDevice(UUID userId, String endpoint, String p256dh, String auth) {
        if (!pushSender.isConfigured()) {
            throw ApiException.conflict("PUSH_UNAVAILABLE", "Phone alerts are not set up on this server.");
        }
        if (!endpointPolicy.isAllowed(endpoint) || !validKeys(p256dh, auth)) {
            throw ApiException.badRequest("INVALID_SUBSCRIPTION", "This browser's push subscription is not supported.");
        }
        transaction.executeWithoutResult(tx -> {
            // A shared phone belongs to whoever turned alerts on last.
            jdbc.update("DELETE FROM push_subscriptions WHERE endpoint_hash = ?", hash(endpoint));
            jdbc.update("""
                    INSERT INTO push_subscriptions (id, user_id, endpoint, endpoint_hash, p256dh, auth_secret, created_at)
                    VALUES (?, ?, ?, ?, ?, ?, ?)
                    """, bytes(UUID.randomUUID()), bytes(userId), endpoint, hash(endpoint), p256dh, auth, ts(clock.instant()));
            List<byte[]> ids = jdbc.queryForList(
                    "SELECT id FROM push_subscriptions WHERE user_id = ? ORDER BY created_at DESC, id", byte[].class, bytes(userId));
            ids.stream().skip(MAX_DEVICES).forEach(id -> jdbc.update("DELETE FROM push_subscriptions WHERE id = ?", id));
        });
        return getSettings(userId);
    }

    public AlertSettings removePushDevice(UUID userId, String endpoint) {
        transaction.executeWithoutResult(tx -> jdbc.update(
                "DELETE FROM push_subscriptions WHERE user_id = ? AND endpoint_hash = ?", bytes(userId), hash(endpoint)));
        return getSettings(userId);
    }

    // ---- Outbox ------------------------------------------------------------

    /** Runs inside the queue transaction, so a rolled-back change leaves no alert behind. */
    @EventListener
    @Transactional(propagation = Propagation.MANDATORY)
    public void enqueue(TicketAlertEvent event) {
        if (event.kind() != TicketAlertEvent.Kind.NEAR_TURN) {
            // An unsent "almost your turn" is only noise once something newer has happened.
            jdbc.update("""
                    UPDATE alert_outbox SET status = 'EXPIRED', finished_at = ?
                    WHERE ticket_id = ? AND status = 'PENDING'
                    """, ts(clock.instant()), bytes(event.ticketId()));
        }
        if (emailSender.isConfigured() && exists(
                "SELECT COUNT(*) FROM alert_settings WHERE user_id = ? AND email_enabled = TRUE AND email_verified_at IS NOT NULL",
                bytes(event.ownerId()))) {
            insert(event, "EMAIL");
        }
        if (pushSender.isConfigured() && exists(
                "SELECT COUNT(*) FROM push_subscriptions WHERE user_id = ?", bytes(event.ownerId()))) {
            insert(event, "PUSH");
        }
    }

    private void insert(TicketAlertEvent e, String channel) {
        // Safe to check first: every change to this ticket holds the queue lock. The unique key is the backstop.
        if (exists("SELECT COUNT(*) FROM alert_outbox WHERE ticket_id = ? AND kind = ? AND entered_at = ? AND channel = ?",
                bytes(e.ticketId()), e.kind().name(), ts(e.enteredAt()), channel)) {
            return;
        }
        Instant now = clock.instant();
        jdbc.update("""
                INSERT INTO alert_outbox (id, ticket_id, user_id, channel, kind, entered_at, title, body,
                                          status, attempts, next_attempt_at, created_at)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, 'PENDING', 0, ?, ?)
                """, bytes(UUID.randomUUID()), bytes(e.ticketId()), bytes(e.ownerId()), channel, e.kind().name(),
                ts(e.enteredAt()), AlertMessages.title(e), AlertMessages.body(e, zone), ts(now), ts(now));
    }

    // ---- Helpers -----------------------------------------------------------

    private void requireEmail() {
        if (!emailSender.isConfigured()) {
            throw ApiException.conflict("EMAIL_UNAVAILABLE", "Email alerts are not set up on this server.");
        }
    }

    private SettingsRow lockRow(UUID userId) {
        jdbc.update("INSERT INTO alert_settings (user_id) VALUES (?) ON DUPLICATE KEY UPDATE user_id = user_id", bytes(userId));
        return readRows(userId, " FOR UPDATE").getFirst();
    }

    private List<SettingsRow> readRows(UUID userId, String suffix) {
        return jdbc.query("SELECT * FROM alert_settings WHERE user_id = ?" + suffix, (rs, n) -> new SettingsRow(
                rs.getBoolean("email_enabled"),
                instant(rs.getTimestamp("email_verified_at")),
                rs.getString("code_hash"),
                instant(rs.getTimestamp("code_expires_at")),
                rs.getInt("code_attempts"),
                instant(rs.getTimestamp("code_sent_at")),
                rs.getObject("codes_sent_on", LocalDate.class),
                rs.getInt("codes_sent_count")), bytes(userId));
    }

    private boolean exists(String sql, Object... args) {
        Integer count = jdbc.queryForObject(sql, Integer.class, args);
        return count != null && count > 0;
    }

    private static boolean validKeys(String p256dh, String auth) {
        try {
            WebPushCrypto.publicKey(WebPushSender.decode(p256dh));
            return WebPushSender.decode(auth).length == 16;
        } catch (GeneralSecurityException | IllegalArgumentException ex) {
            return false;
        }
    }

    private static ApiException tooMany(String code, String message) {
        return new ApiException(HttpStatus.TOO_MANY_REQUESTS, code, message);
    }

    static String hash(String value) {
        try {
            return HexFormat.of().formatHex(
                    MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8)));
        } catch (GeneralSecurityException ex) {
            throw new IllegalStateException("SHA-256 unavailable", ex);
        }
    }

    static byte[] bytes(UUID id) {
        return ByteBuffer.allocate(16).putLong(id.getMostSignificantBits()).putLong(id.getLeastSignificantBits()).array();
    }

    static UUID uuid(byte[] raw) {
        ByteBuffer buffer = ByteBuffer.wrap(raw);
        return new UUID(buffer.getLong(), buffer.getLong());
    }

    static Timestamp ts(Instant instant) {
        return Timestamp.from(instant);
    }

    private static Instant instant(Timestamp ts) {
        return ts == null ? null : ts.toInstant();
    }
}
