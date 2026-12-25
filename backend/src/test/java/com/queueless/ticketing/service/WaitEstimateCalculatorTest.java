package com.queueless.ticketing.service;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Duration;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

class WaitEstimateCalculatorTest {

    @Test
    void requiredCase_meanThree_twoBusyCounters_sevenAhead_isTenPointFive_aboutElevenMin() {
        WaitEstimateCalculator.EstimateResult result = WaitEstimateCalculator.estimate(
                BigDecimal.valueOf(3),
                2,
                2,
                7,
                false);

        assertNotNull(result);
        assertEquals(0, result.exactMinutes().compareTo(new BigDecimal("10.5")));
        assertEquals(11, result.roundedMinutes());
        assertEquals("about 11 min", result.label());
    }

    @Test
    void idleCounter_zeroAhead_isLessThanAMinute() {
        WaitEstimateCalculator.EstimateResult result = WaitEstimateCalculator.estimate(
                BigDecimal.valueOf(3),
                2,
                0,
                0,
                false);

        assertNotNull(result);
        assertEquals(0, result.exactMinutes().compareTo(BigDecimal.ZERO));
        assertEquals(0, result.roundedMinutes());
        assertEquals("less than a minute", result.label());
    }

    @Test
    void pausedOrNoOpenCounters_returnsNull() {
        assertNull(WaitEstimateCalculator.estimate(BigDecimal.valueOf(3), 2, 1, 3, true));
        assertNull(WaitEstimateCalculator.estimate(BigDecimal.valueOf(3), 0, 0, 3, false));
    }

    @Test
    void fewerThanFiveSamples_usesConfiguredDefault() {
        List<Duration> fourSamples = List.of(
                Duration.ofMinutes(10),
                Duration.ofMinutes(10),
                Duration.ofMinutes(10),
                Duration.ofMinutes(10));
        assertEquals(0, WaitEstimateCalculator.computeMeanMinutes(fourSamples, 3).compareTo(BigDecimal.valueOf(3)));
    }

    @Test
    void fiveOrMoreSamples_averagesUpToTwentyMostRecent() {
        List<Duration> samples = List.of(
                Duration.ofMinutes(2),
                Duration.ofMinutes(4),
                Duration.ofMinutes(6),
                Duration.ofMinutes(8),
                Duration.ofMinutes(10));
        assertEquals(0, WaitEstimateCalculator.computeMeanMinutes(samples, 3).compareTo(BigDecimal.valueOf(6)));
    }
}
