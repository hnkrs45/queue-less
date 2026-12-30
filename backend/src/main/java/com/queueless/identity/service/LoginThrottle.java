package com.queueless.identity.service;

import com.queueless.common.error.ApiException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Slows password guessing: 10 failures for one email within 5 minutes block sign-in for that email
 * until the window ends. Counted per email because a whole campus can share one IP address.
 * Held in memory: a restart only resets the counts, and no queue rule depends on it.
 */
@Component
public class LoginThrottle {

    static final int MAX_FAILURES = 10;
    static final Duration WINDOW = Duration.ofMinutes(5);
    private static final int MAX_TRACKED = 10_000;

    private record Failures(int count, Instant windowStart) {}

    private final Map<String, Failures> failures = new ConcurrentHashMap<>();
    private final Clock clock;

    public LoginThrottle(Clock clock) {
        this.clock = clock;
    }

    public void check(String email) {
        Failures f = failures.get(email);
        if (f != null && f.count() >= MAX_FAILURES && !expired(f)) {
            throw new ApiException(HttpStatus.TOO_MANY_REQUESTS, "TOO_MANY_ATTEMPTS",
                    "Too many failed sign-ins for this email. Try again in a few minutes.");
        }
    }

    public void recordFailure(String email) {
        if (failures.size() >= MAX_TRACKED) {
            failures.values().removeIf(this::expired);
            if (failures.size() >= MAX_TRACKED) {
                failures.clear();
            }
        }
        failures.compute(email, (k, f) -> f == null || expired(f)
                ? new Failures(1, clock.instant())
                : new Failures(f.count() + 1, f.windowStart()));
    }

    public void clear(String email) {
        failures.remove(email);
    }

    private boolean expired(Failures f) {
        return !clock.instant().isBefore(f.windowStart().plus(WINDOW));
    }
}
