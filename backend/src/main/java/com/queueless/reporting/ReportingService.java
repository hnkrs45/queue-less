package com.queueless.reporting;

import com.queueless.common.error.ApiException;
import com.queueless.configuration.service.ConfigurationService;
import com.queueless.configuration.service.ConfigurationService.ServiceSummary;
import com.queueless.identity.service.IdentityService;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.ByteBuffer;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;

@Service
public class ReportingService {

    private final JdbcTemplate jdbcTemplate;
    private final ConfigurationService configurationService;
    private final IdentityService identityService;
    private final ZoneId zoneId;

    public ReportingService(
            JdbcTemplate jdbcTemplate,
            ConfigurationService configurationService,
            IdentityService identityService,
            @Value("${app.timezone:Asia/Kolkata}") String timezone) {
        this.jdbcTemplate = jdbcTemplate;
        this.configurationService = configurationService;
        this.identityService = identityService;
        this.zoneId = ZoneId.of(timezone);
    }

    @Transactional(readOnly = true)
    public ReportResponse generateReport(UUID actorId, UUID serviceId, LocalDate fromDate, LocalDate toDate, UUID counterId) {
        ServiceSummary svc = configurationService.getService(serviceId);
        identityService.requireStaffForDepartment(actorId, svc.departmentId());

        if (fromDate.isAfter(toDate)) {
            throw ApiException.badRequest("INVALID_DATE_RANGE", "The start date must not be after the end date.");
        }

        StringBuilder where = new StringBuilder(" WHERE q.service_id = ? AND q.local_date BETWEEN ? AND ? ");
        List<Object> params = new ArrayList<>();
        params.add(uuidToBytes(serviceId));
        params.add(fromDate);
        params.add(toDate);
        if (counterId != null) {
            where.append(" AND t.counter_id = ? ");
            params.add(uuidToBytes(counterId));
        }

        String sql = """
                SELECT t.status,
                       t.entered_at,
                       t.started_at,
                       t.ended_at,
                       t.created_at,
                       c.name AS counter_name
                FROM tickets t
                JOIN daily_queues q ON t.queue_id = q.id
                LEFT JOIN counters c ON t.counter_id = c.id
                """ + where;

        List<TicketRow> rows = jdbcTemplate.query(sql, (rs, rowNum) -> {
            String status = rs.getString("status");
            Instant enteredAt = toInstant(rs.getTimestamp("entered_at"));
            Instant startedAt = toInstant(rs.getTimestamp("started_at"));
            Instant endedAt = toInstant(rs.getTimestamp("ended_at"));
            Instant createdAt = toInstant(rs.getTimestamp("created_at"));
            String counterName = rs.getString("counter_name");
            return new TicketRow(status, enteredAt, startedAt, endedAt, createdAt, counterName);
        }, params.toArray());

        long issuedTickets = rows.size();
        long completedTickets = 0;
        long missedTickets = 0;
        long cancelledTickets = 0;

        double totalWaitMinutes = 0.0;
        long waitSamples = 0;
        double totalServiceMinutes = 0.0;
        long serviceSamples = 0;

        Map<String, Long> completedByCounter = new TreeMap<>();
        Map<Integer, Long> joinsByLocalHour = new TreeMap<>();

        for (TicketRow r : rows) {
            int hour = r.createdAt().atZone(zoneId).getHour();
            joinsByLocalHour.merge(hour, 1L, Long::sum);

            switch (r.status()) {
                case "COMPLETED" -> {
                    completedTickets++;
                    if (r.enteredAt() != null && r.startedAt() != null) {
                        totalWaitMinutes += Duration.between(r.enteredAt(), r.startedAt()).toMillis() / 60000.0;
                        waitSamples++;
                    }
                    if (r.startedAt() != null && r.endedAt() != null) {
                        totalServiceMinutes += Duration.between(r.startedAt(), r.endedAt()).toMillis() / 60000.0;
                        serviceSamples++;
                    }
                    if (r.counterName() != null) {
                        completedByCounter.merge(r.counterName(), 1L, Long::sum);
                    }
                }
                case "MISSED" -> missedTickets++;
                case "CANCELLED" -> cancelledTickets++;
                default -> { /* active statuses */ }
            }
        }

        // Zero denominator returns null (no value), NEVER 0
        BigDecimal meanWaitMinutes = waitSamples == 0 ? null
                : BigDecimal.valueOf(totalWaitMinutes / waitSamples).setScale(2, RoundingMode.HALF_UP);
        BigDecimal meanServiceMinutes = serviceSamples == 0 ? null
                : BigDecimal.valueOf(totalServiceMinutes / serviceSamples).setScale(2, RoundingMode.HALF_UP);
        BigDecimal abandonmentRate = issuedTickets == 0 ? null
                : BigDecimal.valueOf((double) (missedTickets + cancelledTickets) / issuedTickets)
                        .setScale(4, RoundingMode.HALF_UP);

        return new ReportResponse(
                serviceId,
                svc.name(),
                fromDate,
                toDate,
                counterId,
                issuedTickets,
                completedTickets,
                missedTickets,
                cancelledTickets,
                meanWaitMinutes,
                meanServiceMinutes,
                abandonmentRate,
                completedByCounter,
                joinsByLocalHour);
    }

    static byte[] uuidToBytes(UUID uuid) {
        ByteBuffer bb = ByteBuffer.allocate(16);
        bb.putLong(uuid.getMostSignificantBits());
        bb.putLong(uuid.getLeastSignificantBits());
        return bb.array();
    }

    private static Instant toInstant(Timestamp ts) {
        return ts == null ? null : ts.toInstant();
    }

    private record TicketRow(
            String status,
            Instant enteredAt,
            Instant startedAt,
            Instant endedAt,
            Instant createdAt,
            String counterName) {}

    public record ReportResponse(
            UUID serviceId,
            String serviceName,
            LocalDate from,
            LocalDate to,
            UUID counterId,
            long issuedTickets,
            long completedTickets,
            long finalMissedTickets,
            long cancelledTickets,
            BigDecimal meanWaitMinutes,
            BigDecimal meanServiceMinutes,
            BigDecimal dayEndAbandonmentRate,
            Map<String, Long> completedByCounter,
            Map<Integer, Long> joinsByLocalHour) {}
}
