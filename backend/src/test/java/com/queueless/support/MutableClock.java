package com.queueless.support;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;

/** Follows real time until a test pins it. */
public class MutableClock extends Clock {

    private volatile Instant pinned;

    public void set(String localDateTimeInKolkata) {
        pinned = java.time.LocalDateTime.parse(localDateTimeInKolkata).atZone(ZoneId.of("Asia/Kolkata")).toInstant();
    }

    public void advance(Duration d) { pinned = instant().plus(d); }
    public void useRealTime() { pinned = null; }

    @Override public Instant instant() { return pinned != null ? pinned : Instant.now(); }
    @Override public ZoneId getZone() { return ZoneOffset.UTC; }
    @Override public Clock withZone(ZoneId zone) { return Clock.fixed(instant(), zone); }
}
