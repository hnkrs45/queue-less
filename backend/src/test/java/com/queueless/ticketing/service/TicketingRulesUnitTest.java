package com.queueless.ticketing.service;

import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TicketingRulesUnitTest {

    private static final ZoneId KOLKATA = ZoneId.of("Asia/Kolkata");

    @Test
    void kolkataMidnightBoundary() {
        // 18:29:59Z is 23:59:59 IST on 2026-12-25
        Instant oneSecBefore = Instant.parse("2026-12-25T18:29:59Z");
        // 18:30:00Z is 00:00:00 IST on 2026-12-26
        Instant atMidnight = Instant.parse("2026-12-25T18:30:00Z");

        assertEquals(LocalDate.of(2026, 12, 25), ZonedDateTime.ofInstant(oneSecBefore, KOLKATA).toLocalDate());
        assertEquals(LocalDate.of(2026, 12, 26), ZonedDateTime.ofInstant(atMidnight, KOLKATA).toLocalDate());
    }

    @Test
    void operatingHoursBounds() {
        LocalTime open = LocalTime.of(9, 0);
        LocalTime close = LocalTime.of(17, 0);

        assertFalse(TicketingServiceImpl.isWithinHours(LocalTime.of(8, 59, 59), open, close));
        assertTrue(TicketingServiceImpl.isWithinHours(LocalTime.of(9, 0, 0), open, close));
        assertTrue(TicketingServiceImpl.isWithinHours(LocalTime.of(16, 59, 59), open, close));
        assertFalse(TicketingServiceImpl.isWithinHours(LocalTime.of(17, 0, 0), open, close));
    }

    @Test
    void formatTicketCode() {
        assertEquals("DOC-001", TicketingServiceImpl.formatCode("DOC", 1));
        assertEquals("DOC-042", TicketingServiceImpl.formatCode("DOC", 42));
        assertEquals("DOC-120", TicketingServiceImpl.formatCode("DOC", 120));
    }
}
