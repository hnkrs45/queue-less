package com.queueless.ticketing.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Duration;
import java.util.List;
import java.util.PriorityQueue;

/**
 * Pure wait estimate calculation following AGENTS.md section 3:
 * 1. mean = average of (ended_at - started_at) over the service's last 20 completed visits.
 *    With fewer than 5, use the configured default (default 3 minutes).
 * 2. Each open counter has a time until free: 0 if idle, mean / 2 if it has an active ticket.
 * 3. For each waiting visitor ahead, take the counter with the smallest time and add mean to it.
 * 4. The estimate is the smallest time left. Round half up to whole minutes and show "about N min";
 *    show "less than a minute" for 0.
 * 5. Return null (no estimate) while paused or with no open counter.
 */
public final class WaitEstimateCalculator {

    private WaitEstimateCalculator() {}

    public static BigDecimal computeMeanMinutes(List<Duration> recentServiceDurations, int defaultServiceMinutes) {
        if (recentServiceDurations == null || recentServiceDurations.size() < 5) {
            return BigDecimal.valueOf(defaultServiceMinutes);
        }
        int limit = Math.min(recentServiceDurations.size(), 20);
        double totalSeconds = 0.0;
        for (int i = 0; i < limit; i++) {
            totalSeconds += Math.max(0.0, recentServiceDurations.get(i).toMillis() / 1000.0);
        }
        double meanMinutes = (totalSeconds / limit) / 60.0;
        return BigDecimal.valueOf(meanMinutes);
    }

    public static EstimateResult estimate(
            BigDecimal meanMinutes,
            int openCounterCount,
            int busyOpenCounterCount,
            long peopleAhead,
            boolean queuePaused) {
        if (queuePaused || openCounterCount <= 0) {
            return null;
        }
        int busy = Math.min(busyOpenCounterCount, openCounterCount);
        int idle = openCounterCount - busy;

        double mean = meanMinutes.doubleValue();
        double halfMean = mean / 2.0;

        PriorityQueue<Double> counters = new PriorityQueue<>(openCounterCount);
        for (int i = 0; i < idle; i++) {
            counters.add(0.0);
        }
        for (int i = 0; i < busy; i++) {
            counters.add(halfMean);
        }

        for (long i = 0; i < peopleAhead; i++) {
            double earliest = counters.poll();
            counters.add(earliest + mean);
        }

        double exact = counters.peek();
        BigDecimal exactDecimal = BigDecimal.valueOf(exact).setScale(2, RoundingMode.HALF_UP).stripTrailingZeros();
        int roundedMinutes = BigDecimal.valueOf(exact).setScale(0, RoundingMode.HALF_UP).intValue();
        String label = roundedMinutes == 0 ? "less than a minute" : "about " + roundedMinutes + " min";
        return new EstimateResult(exactDecimal, roundedMinutes, label);
    }

    public record EstimateResult(BigDecimal exactMinutes, int roundedMinutes, String label) {}
}
