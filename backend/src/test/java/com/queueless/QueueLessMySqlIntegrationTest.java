package com.queueless;

import com.queueless.configuration.domain.Counter;
import com.queueless.configuration.domain.QueueServiceEntity;
import com.queueless.configuration.repo.CounterRepository;
import com.queueless.configuration.repo.QueueServiceRepository;
import com.queueless.identity.domain.Department;
import com.queueless.identity.domain.Organization;
import com.queueless.identity.domain.StaffAssignment;
import com.queueless.identity.domain.StaffRole;
import com.queueless.identity.repo.DepartmentRepository;
import com.queueless.identity.repo.OrganizationRepository;
import com.queueless.identity.repo.StaffAssignmentRepository;
import com.queueless.identity.service.IdentityServiceImpl;
import com.queueless.reporting.ReportingService;
import com.queueless.support.TestSchemaGuard;
import com.queueless.ticketing.api.TicketingDtos.TicketResponse;
import com.queueless.ticketing.domain.QueueStatus;
import com.queueless.ticketing.domain.TicketStatus;
import com.queueless.ticketing.service.TicketingService;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;

import java.math.BigDecimal;
import java.nio.ByteBuffer;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Full MySQL integration & concurrency suite.
 * Runs against TEST_DB_SCHEMA (MUST end in "_test").
 * Never touches any other schema on the server.
 */
@SpringBootTest
@ActiveProfiles("test")
@EnabledIfEnvironmentVariable(named = "TEST_DB_PASSWORD", matches = ".+")
class QueueLessMySqlIntegrationTest {

    @Autowired private JdbcTemplate jdbcTemplate;
    @Autowired private OrganizationRepository orgRepo;
    @Autowired private DepartmentRepository deptRepo;
    @Autowired private StaffAssignmentRepository staffAssignmentRepo;
    @Autowired private QueueServiceRepository serviceRepo;
    @Autowired private CounterRepository counterRepo;
    @Autowired private IdentityServiceImpl identityService;
    @Autowired private TicketingService ticketingService;
    @Autowired private ReportingService reportingService;
    @Autowired private Clock clock;

    private UUID orgId;
    private UUID deptId;
    private UUID adminId;
    private UUID serviceId;
    private UUID counter1Id;
    private UUID counter2Id;

    @BeforeAll
    static void verifySafeSchema() {
        String schema = System.getenv().getOrDefault("TEST_DB_SCHEMA", "queueless_test");
        String url = System.getenv().getOrDefault("TEST_DB_URL", "jdbc:mysql://127.0.0.1:3306/queueless_test");
        TestSchemaGuard.assertSafeTestSchema(schema, url);
    }

    @BeforeEach
    void resetAndSeedFixture() {
        String schema = System.getenv().getOrDefault("TEST_DB_SCHEMA", "queueless_test");
        TestSchemaGuard.assertSafeTestSchema(schema, System.getenv("TEST_DB_URL"));

        jdbcTemplate.execute("SET FOREIGN_KEY_CHECKS = 0");
        for (String table : List.of(
                "alert_outbox", "push_subscriptions", "alert_settings",
                "idempotency_records", "feedback", "queue_events", "ticket_events",
                "tickets", "daily_queues", "counters", "services",
                "staff_assignments", "departments", "organizations", "users")) {
            jdbcTemplate.execute("DELETE FROM " + table);
        }
        jdbcTemplate.execute("SET FOREIGN_KEY_CHECKS = 1");

        Instant now = clock.instant();
        orgId = UUID.randomUUID();
        deptId = UUID.randomUUID();
        serviceId = UUID.randomUUID();
        counter1Id = UUID.randomUUID();
        counter2Id = UUID.randomUUID();

        orgRepo.save(new Organization(orgId, "Test Campus", now));
        deptRepo.save(new Department(deptId, orgId, "Exam Dept", now));
        adminId = identityService.registerVisitor("admin@test.local", "Password123!", "Admin").id();
        staffAssignmentRepo.save(new StaffAssignment(UUID.randomUUID(), adminId, orgId, null, StaffRole.ADMIN, now));

        // Open 00:00 to 23:59 so tests pass at any time of day in Asia/Kolkata
        serviceRepo.save(new QueueServiceEntity(
                serviceId, deptId, "Document Collection", "DOC",
                LocalTime.of(0, 0), LocalTime.of(23, 59, 59),
                100, 180, 3, now));
        counterRepo.save(new Counter(counter1Id, serviceId, "Counter 1", false, null, now));
        counterRepo.save(new Counter(counter2Id, serviceId, "Counter 2", false, null, now));
    }

    @Test
    void caseInsensitiveEmailUniquenessIsEnforced() {
        identityService.registerVisitor("Student@Example.EDU", "Password123!", "Student A");
        assertThrows(RuntimeException.class, () ->
                identityService.registerVisitor("student@example.edu", "Password123!", "Student B"));
    }

    @Test
    void generatedColumnUniqueConstraintsEnforcedInSql() {
        UUID op1 = identityService.registerVisitor("op1@test.local", "Password123!", "Op 1").id();
        identityService.assignStaff(adminId, op1, orgId, deptId, StaffRole.OPERATOR);
        UUID queueId = ticketingService.openTodayQueue(adminId, serviceId).id();

        ticketingService.updateCounter(op1, counter1Id, true, null);
        // Attempt direct SQL violation: same operator holding second open counter
        assertThrows(DataIntegrityViolationException.class, () ->
                jdbcTemplate.update(
                        "UPDATE counters SET is_open = 1, current_operator_id = ? WHERE id = ?",
                        toBytes(op1), toBytes(counter2Id)));

        UUID v1 = identityService.registerVisitor("v1@test.local", "Password123!", "V1").id();
        ticketingService.joinQueue(v1, queueId, "k-sql-1", null);
        // Attempt direct SQL violation: second active ticket for same owner in same queue
        assertThrows(DataIntegrityViolationException.class, () ->
                jdbcTemplate.update(
                        "INSERT INTO tickets (id, queue_id, owner_id, number, code, status, entered_at, recall_count, created_at, updated_at) " +
                                "VALUES (?, ?, ?, 999, 'DOC-999', 'WAITING', UTC_TIMESTAMP(6), 0, UTC_TIMESTAMP(6), UTC_TIMESTAMP(6))",
                        toBytes(UUID.randomUUID()), toBytes(queueId), toBytes(v1)));
    }

    @Test
    void fiftySimultaneousJoinsForTenPlacesYieldExactlyTenTickets() throws Exception {
        serviceRepo.findById(serviceId).ifPresent(svc -> {
            svc.updateConfig(svc.getName(), LocalTime.of(0, 0), LocalTime.of(23, 59, 59), 10, 180, 3, clock.instant());
            serviceRepo.saveAndFlush(svc);
        });
        UUID queueId = ticketingService.openTodayQueue(adminId, serviceId).id();

        List<UUID> users = new ArrayList<>();
        for (int i = 0; i < 50; i++) {
            users.add(identityService.registerVisitor("race-" + i + "@test.local", "Password123!", "User " + i).id());
        }

        ExecutorService pool = Executors.newFixedThreadPool(50);
        CountDownLatch ready = new CountDownLatch(50);
        CountDownLatch go = new CountDownLatch(1);
        AtomicInteger created = new AtomicInteger();
        AtomicInteger refused = new AtomicInteger();
        Set<Integer> numbers = Collections.synchronizedSet(new HashSet<>());

        List<Future<?>> futures = new ArrayList<>();
        for (int i = 0; i < 50; i++) {
            final UUID uid = users.get(i);
            final String key = "race-key-" + i;
            futures.add(pool.submit(() -> {
                ready.countDown();
                try {
                    if (!go.await(15, TimeUnit.SECONDS)) {
                        throw new RuntimeException("Timed out waiting on start latch");
                    }
                    TicketingService.CommandResult<TicketResponse> res =
                            ticketingService.joinQueue(uid, queueId, key, null);
                    if (res.httpStatus() == 201) {
                        created.incrementAndGet();
                        numbers.add(res.body().number());
                    }
                } catch (InterruptedException ie) {
                    Thread.currentThread().interrupt();
                    throw new RuntimeException(ie);
                } catch (RuntimeException ex) {
                    refused.incrementAndGet();
                }
            }));
        }

        assertTrue(ready.await(15, TimeUnit.SECONDS), "All 50 worker threads should be ready");
        go.countDown();
        for (Future<?> f : futures) f.get(30, TimeUnit.SECONDS);
        pool.shutdown();

        assertEquals(10, created.get());
        assertEquals(40, refused.get());
        assertEquals(10, numbers.size());
    }

    @Test
    void twoCountersRacingForOneTicketRepeatedHundredTimes() throws Exception {
        UUID op1 = identityService.registerVisitor("c1@test.local", "Password123!", "Op 1").id();
        UUID op2 = identityService.registerVisitor("c2@test.local", "Password123!", "Op 2").id();
        identityService.assignStaff(adminId, op1, orgId, deptId, StaffRole.OPERATOR);
        identityService.assignStaff(adminId, op2, orgId, deptId, StaffRole.OPERATOR);
        ticketingService.updateCounter(op1, counter1Id, true, null);
        ticketingService.updateCounter(op2, counter2Id, true, null);

        UUID queueId = ticketingService.openTodayQueue(adminId, serviceId).id();
        ExecutorService pool = Executors.newFixedThreadPool(2);

        for (int round = 0; round < 100; round++) {
            UUID visitor = identityService.registerVisitor("r" + round + "@test.local", "Password123!", "V" + round).id();
            ticketingService.joinQueue(visitor, queueId, "j-" + round, null);

            CountDownLatch go = new CountDownLatch(1);
            String k1 = "call1-" + round;
            String k2 = "call2-" + round;

            Future<TicketingService.CommandResult<TicketResponse>> f1 = pool.submit(() -> {
                go.await();
                return ticketingService.callNext(op1, counter1Id, k1, null);
            });
            Future<TicketingService.CommandResult<TicketResponse>> f2 = pool.submit(() -> {
                go.await();
                return ticketingService.callNext(op2, counter2Id, k2, null);
            });
            go.countDown();

            var r1 = f1.get();
            var r2 = f2.get();
            int successes = (r1.httpStatus() == 200 ? 1 : 0) + (r2.httpStatus() == 200 ? 1 : 0);
            int empties = (r1.httpStatus() == 204 ? 1 : 0) + (r2.httpStatus() == 204 ? 1 : 0);
            assertEquals(1, successes, "Round " + round + " must have exactly 1 winner");
            assertEquals(1, empties, "Round " + round + " must have exactly 1 204");

            // Retrying winner replays the same ticket
            UUID winnerOp = r1.httpStatus() == 200 ? op1 : op2;
            UUID winnerCounter = r1.httpStatus() == 200 ? counter1Id : counter2Id;
            String winnerKey = r1.httpStatus() == 200 ? k1 : k2;
            TicketResponse winnerTicket = r1.httpStatus() == 200 ? r1.body() : r2.body();

            var replay = ticketingService.callNext(winnerOp, winnerCounter, winnerKey, null);
            assertEquals(200, replay.httpStatus());
            assertEquals(winnerTicket.id(), replay.body().id());

            // Drain ticket so counter is free for next round
            ticketingService.startTicket(winnerOp, winnerTicket.id());
            ticketingService.completeTicket(winnerOp, winnerTicket.id());
        }
        pool.shutdown();
    }

    @Test
    void idempotencyReplayAndConflict() {
        UUID queueId = ticketingService.openTodayQueue(adminId, serviceId).id();
        UUID visitor = identityService.registerVisitor("idem@test.local", "Password123!", "Idem").id();

        var first = ticketingService.joinQueue(visitor, queueId, "idem-1", "payload-a");
        var replay = ticketingService.joinQueue(visitor, queueId, "idem-1", "payload-a");
        assertEquals(first.body().id(), replay.body().id());

        assertThrows(RuntimeException.class, () ->
                ticketingService.joinQueue(visitor, queueId, "idem-1", "payload-b"));
    }

    @Test
    void reportsZeroDenominatorReturnsNull() {
        LocalDate today = LocalDate.now(clock.withZone(ZoneId.of("Asia/Kolkata")));
        var rep = reportingService.generateReport(adminId, serviceId, today, today, null);
        assertEquals(0, rep.issuedTickets());
        assertNull(rep.meanWaitMinutes());
        assertNull(rep.meanServiceMinutes());
        assertNull(rep.dayEndAbandonmentRate());
    }

    @Test
    void queueFinalizeCancelsLeftoverWaitingWithDayEnded() {
        UUID queueId = ticketingService.openTodayQueue(adminId, serviceId).id();
        UUID v = identityService.registerVisitor("wait@test.local", "Password123!", "Wait").id();
        UUID ticketId = ticketingService.joinQueue(v, queueId, "w-1", null).body().id();

        ticketingService.changeQueueStatus(adminId, queueId, QueueStatus.CLOSED, null);
        var fin = ticketingService.finalizeQueue(adminId, queueId);
        assertEquals(QueueStatus.FINALIZED, fin.status());

        var after = ticketingService.getTicket(v, ticketId);
        assertEquals(TicketStatus.CANCELLED, after.status());
        assertNotNull(after.endedAt());
        assertTrue(fin.waitingCount() == 0);
    }

    private static byte[] toBytes(UUID uuid) {
        ByteBuffer bb = ByteBuffer.allocate(16);
        bb.putLong(uuid.getMostSignificantBits());
        bb.putLong(uuid.getLeastSignificantBits());
        return bb.array();
    }
}
