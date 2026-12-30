package com.queueless.support;

import com.queueless.identity.domain.StaffRole;
import com.queueless.identity.service.IdentityServiceImpl;
import com.queueless.ticketing.service.TicketingService;
import com.queueless.ticketing.service.TicketingService.CommandResult;
import com.queueless.ticketing.api.TicketingDtos.TicketResponse;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.sql.Timestamp;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicInteger;

/** The whole application on MySQL, with a movable clock and a stand-in for the email provider. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
@Import(MySqlTestBase.ClockOverride.class)
@EnabledIfEnvironmentVariable(named = "TEST_DB_PASSWORD", matches = ".+")
public abstract class MySqlTestBase {

    @TestConfiguration
    public static class ClockOverride {
        @Bean @Primary public MutableClock mutableClock() { return new MutableClock(); }
    }

    protected static final List<String> EMAILS = new CopyOnWriteArrayList<>();
    protected static final AtomicInteger EMAIL_STATUS = new AtomicInteger(201);
    private static final HttpServer PROVIDER = startProvider();

    @DynamicPropertySource
    static void emailProvider(DynamicPropertyRegistry registry) {
        TestSchemaGuard.assertSafeTestSchema(
                System.getenv().getOrDefault("TEST_DB_SCHEMA", "queueless_test"), System.getenv("TEST_DB_URL"));
        registry.add("app.alerts.email.brevo-api-url", () -> "http://127.0.0.1:" + PROVIDER.getAddress().getPort() + "/");
        registry.add("app.alerts.email.brevo-api-key", () -> "test-only");
        registry.add("app.alerts.email.from-address", () -> "desk@test.local");
    }

    @Autowired protected JdbcTemplate jdbc;
    @Autowired protected IdentityServiceImpl identity;
    @Autowired protected TicketingService ticketing;
    @Autowired protected MutableClock clock;

    protected UUID orgId, deptId, adminId, serviceId, counter1, counter2;
    private int people;

    @BeforeEach
    void resetFixture() {
        clock.useRealTime();
        EMAIL_STATUS.set(201);
        for (String table : List.of(
                "alert_outbox", "push_subscriptions", "alert_settings",
                "idempotency_records", "feedback", "queue_events", "ticket_events",
                "tickets", "daily_queues", "counters", "services",
                "staff_assignments", "departments", "organizations", "users")) {
            jdbc.execute("DELETE FROM " + table);
        }
        EMAILS.clear();
        orgId = UUID.randomUUID();
        deptId = UUID.randomUUID();
        Timestamp now = Timestamp.from(clock.instant());
        jdbc.update("INSERT INTO organizations (id, name, created_at) VALUES (?, 'Test Campus', ?)", bytes(orgId), now);
        jdbc.update("INSERT INTO departments (id, organization_id, name, created_at) VALUES (?, ?, 'Exam Dept', ?)",
                bytes(deptId), bytes(orgId), now);
        adminId = visitor();
        jdbc.update("INSERT INTO staff_assignments (id, user_id, organization_id, role, created_at) VALUES (?, ?, ?, 'ADMIN', ?)",
                bytes(UUID.randomUUID()), bytes(adminId), bytes(orgId), now);
        serviceId = service(deptId, "00:00:00", "23:59:59");
        counter1 = counter(serviceId, "Counter 1");
        counter2 = counter(serviceId, "Counter 2");
    }

    protected UUID service(UUID dept, String opens, String closes) {
        UUID id = UUID.randomUUID();
        Timestamp now = Timestamp.from(clock.instant());
        jdbc.update("""
                INSERT INTO services (id, department_id, name, prefix, opening_time, closing_time, daily_capacity,
                                      grace_seconds, default_service_minutes, created_at, updated_at)
                VALUES (?, ?, 'Document Collection', 'DOC', ?, ?, 100, 180, 3, ?, ?)
                """, bytes(id), bytes(dept), opens, closes, now, now);
        return id;
    }

    protected UUID counter(UUID service, String name) {
        UUID id = UUID.randomUUID();
        Timestamp now = Timestamp.from(clock.instant());
        jdbc.update("INSERT INTO counters (id, service_id, name, is_open, created_at, updated_at) VALUES (?, ?, ?, 0, ?, ?)",
                bytes(id), bytes(service), name, now, now);
        return id;
    }

    protected UUID visitor() {
        return identity.registerVisitor("person" + ++people + "@test.local", "Password123!", "Person " + people).id();
    }

    protected UUID operator() {
        UUID id = visitor();
        identity.assignStaff(adminId, id, orgId, deptId, StaffRole.OPERATOR);
        return id;
    }

    protected TicketResponse join(UUID visitor, UUID queue) {
        return ticketing.joinQueue(visitor, queue, UUID.randomUUID().toString(), null).body();
    }

    protected CommandResult<TicketResponse> call(UUID operator, UUID counter) {
        return ticketing.callNext(operator, counter, UUID.randomUUID().toString(), null);
    }

    protected static byte[] bytes(UUID id) {
        return ByteBuffer.allocate(16).putLong(id.getMostSignificantBits()).putLong(id.getLeastSignificantBits()).array();
    }

    private static HttpServer startProvider() {
        try {
            HttpServer server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
            server.createContext("/", exchange -> {
                EMAILS.add(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
                exchange.sendResponseHeaders(EMAIL_STATUS.get(), -1);
                exchange.close();
            });
            server.start();
            return server;
        } catch (IOException ex) {
            throw new IllegalStateException(ex);
        }
    }
}
