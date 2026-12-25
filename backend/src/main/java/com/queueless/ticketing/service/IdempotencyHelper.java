package com.queueless.ticketing.service;

import com.queueless.common.error.ApiException;
import com.queueless.ticketing.domain.IdempotencyRecord;
import com.queueless.ticketing.repo.IdempotencyRecordRepository;
import org.springframework.stereotype.Component;
import tools.jackson.databind.ObjectMapper;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Clock;
import java.util.HexFormat;
import java.util.Optional;
import java.util.UUID;

@Component
public class IdempotencyHelper {

    private final IdempotencyRecordRepository repository;
    private final ObjectMapper objectMapper;
    private final Clock clock;

    public IdempotencyHelper(
            IdempotencyRecordRepository repository,
            ObjectMapper objectMapper,
            Clock clock) {
        this.repository = repository;
        this.objectMapper = objectMapper;
        this.clock = clock;
    }

    public String requireValidKey(String rawKey) {
        if (rawKey == null || rawKey.isBlank()) {
            throw ApiException.badRequest("IDEMPOTENCY_KEY_REQUIRED", "Idempotency-Key header is required.");
        }
        String trimmed = rawKey.trim();
        if (trimmed.length() > 128) {
            throw ApiException.badRequest("IDEMPOTENCY_KEY_INVALID", "Idempotency-Key must be at most 128 characters.");
        }
        return trimmed;
    }

    public String hashPayload(Object payload) {
        String canonical = payload == null ? "" : objectMapper.writeValueAsString(payload);
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] digest = md.digest(canonical.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (Exception ex) {
            throw new IllegalStateException("SHA-256 unavailable", ex);
        }
    }

    public Optional<IdempotencyRecord> checkExisting(UUID actorId, String route, String key, String payloadHash) {
        Optional<IdempotencyRecord> existing = repository.findByActorIdAndRouteAndIdemKey(actorId, route, key);
        if (existing.isPresent()) {
            IdempotencyRecord rec = existing.get();
            if (!rec.getPayloadHash().equals(payloadHash)) {
                throw ApiException.conflict(
                        "IDEMPOTENCY_CONFLICT",
                        "Idempotency-Key was already used with a different request payload.");
            }
            return existing;
        }
        return Optional.empty();
    }

    public void saveResult(UUID actorId, String route, String key, String payloadHash, int status, Object body) {
        String json = body == null ? null : objectMapper.writeValueAsString(body);
        repository.save(new IdempotencyRecord(
                UUID.randomUUID(),
                actorId,
                route,
                key,
                payloadHash,
                status,
                json,
                clock.instant()));
    }

    public <T> T deserialize(String json, Class<T> type) {
        if (json == null || json.isBlank()) {
            return null;
        }
        return objectMapper.readValue(json, type);
    }
}
