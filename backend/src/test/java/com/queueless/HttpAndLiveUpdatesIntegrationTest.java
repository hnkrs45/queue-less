package com.queueless;

import com.queueless.common.security.JwtService;
import com.queueless.support.MySqlTestBase;
import com.queueless.ticketing.service.QueueChangedEvent;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.messaging.simp.stomp.StompFrameHandler;
import org.springframework.messaging.simp.stomp.StompHeaders;
import org.springframework.messaging.simp.stomp.StompSession;
import org.springframework.messaging.simp.stomp.StompSessionHandlerAdapter;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.socket.WebSocketHttpHeaders;
import org.springframework.web.socket.client.standard.StandardWebSocketClient;
import org.springframework.web.socket.messaging.WebSocketStompClient;

import java.lang.reflect.Type;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.util.UUID;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class HttpAndLiveUpdatesIntegrationTest extends MySqlTestBase {

    @Value("${local.server.port}") private int port;
    @Autowired private JwtService jwt;
    @Autowired private ApplicationEventPublisher events;
    @Autowired private PlatformTransactionManager transactions;
    private final HttpClient http = HttpClient.newHttpClient();

    private HttpResponse<String> send(String method, String path, UUID user, String body, String... headers) throws Exception {
        HttpRequest.Builder b = HttpRequest.newBuilder(URI.create("http://localhost:" + port + path))
                .method(method, body == null ? HttpRequest.BodyPublishers.noBody() : HttpRequest.BodyPublishers.ofString(body));
        if (body != null) b.header("Content-Type", "application/json");
        if (user != null) b.header("Authorization", "Bearer " + jwt.issueToken(user).token());
        if (headers.length > 0) b.headers(headers);
        return http.send(b.build(), HttpResponse.BodyHandlers.ofString());
    }

    private void expect(int status, String code, HttpResponse<String> response) {
        assertEquals(status, response.statusCode(), response.body());
        assertTrue(response.body().contains("\"code\":\"" + code + "\""), response.body());
        assertTrue(response.headers().firstValue("Content-Type").orElse("").startsWith("application/problem+json"));
    }

    @Test
    void badRequestsGetAClearClientErrorNotAServerError() throws Exception {
        expect(400, "MALFORMED_REQUEST", send("POST", "/api/v1/auth/login", null, "{bad"));
        expect(400, "VALIDATION_ERROR", send("POST", "/api/v1/auth/login", null, "{}"));
        expect(400, "PASSWORD_TOO_LONG", send("POST", "/api/v1/auth/register", null,
                "{\"email\":\"long@test.local\",\"displayName\":\"L\",\"password\":\"" + "a".repeat(73) + "\"}"));
        expect(400, "MISSING_PARAMETER", send("GET", "/api/v1/reports", adminId, null));
        expect(400, "INVALID_PARAMETER", send("GET", "/api/v1/services/not-a-uuid", null, null));
        expect(404, "NOT_FOUND", send("GET", "/nothing-here", null, null));
        expect(404, "SERVICE_NOT_FOUND", send("GET", "/api/v1/services/" + UUID.randomUUID(), null, null));
        expect(405, "METHOD_NOT_ALLOWED", send("DELETE", "/api/v1/services/" + serviceId, adminId, null));
        UUID queue = ticketing.openTodayQueue(adminId, serviceId).id();
        expect(400, "IDEMPOTENCY_KEY_REQUIRED", send("POST", "/api/v1/queues/" + queue + "/tickets", visitor(), null));
    }

    @Test
    void signInRulesHold() throws Exception {
        expect(401, "UNAUTHORIZED", send("GET", "/api/v1/me", null, null));
        expect(401, "UNAUTHORIZED", send("GET", "/api/v1/me", null, null, "Authorization", "Bearer nonsense"));
        clock.set("2026-01-01T10:00:00"); // a token issued then expired an hour later
        String expired = jwt.issueToken(adminId).token();
        clock.useRealTime();
        expect(401, "UNAUTHORIZED", send("GET", "/api/v1/me", null, null, "Authorization", "Bearer " + expired));

        HttpResponse<String> sneaky = send("POST", "/api/v1/auth/register", null,
                "{\"email\":\"Sneaky@Test.local\",\"displayName\":\"S\",\"password\":\"Password123!\",\"role\":\"ADMIN\"}");
        assertEquals(201, sneaky.statusCode());
        assertTrue(sneaky.body().contains("\"assignments\":[]"));
        expect(409, "EMAIL_EXISTS", send("POST", "/api/v1/auth/register", null,
                "{\"email\":\"sneaky@test.LOCAL\",\"displayName\":\"S\",\"password\":\"Password123!\"}"));

        String wrong = "{\"email\":\"sneaky@test.local\",\"password\":\"wrong-password\"}";
        for (int i = 0; i < 10; i++) {
            expect(401, "INVALID_CREDENTIALS", send("POST", "/api/v1/auth/login", null, wrong));
        }
        expect(429, "TOO_MANY_ATTEMPTS", send("POST", "/api/v1/auth/login", null, wrong));
    }

    @Test
    void browsersFromOtherSitesAreRefused() throws Exception {
        HttpResponse<String> ok = send("OPTIONS", "/api/v1/services", null, null,
                "Access-Control-Request-Method", "GET", "Origin", "http://localhost:5173");
        assertEquals("http://localhost:5173", ok.headers().firstValue("Access-Control-Allow-Origin").orElse(null));
        assertEquals(403, send("OPTIONS", "/api/v1/services", null, null,
                "Access-Control-Request-Method", "GET", "Origin", "https://evil.test").statusCode());
    }

    @Test
    void publicBoardHoldsNoPrivateData() throws Exception {
        UUID queue = ticketing.openTodayQueue(adminId, serviceId).id();
        UUID owner = visitor();
        UUID ticket = join(owner, queue).id();
        String board = send("GET", "/api/v1/queues/" + queue + "/board", null, null).body();
        assertTrue(board.contains("DOC-001"));
        for (String secret : new String[] {"Person", "@", owner.toString(), ticket.toString()}) {
            assertFalse(board.contains(secret), secret);
        }
        expect(403, "FORBIDDEN", send("GET", "/api/v1/tickets/" + ticket, visitor(), null));
    }

    // ---- WebSocket ---------------------------------------------------------

    private StompSession connect(UUID user) throws Exception {
        StompHeaders headers = new StompHeaders();
        if (user != null) headers.add("Authorization", "Bearer " + jwt.issueToken(user).token());
        WebSocketHttpHeaders handshake = new WebSocketHttpHeaders();
        handshake.setOrigin("http://localhost:5173");
        return new WebSocketStompClient(new StandardWebSocketClient())
                .connectAsync("ws://localhost:" + port + "/ws", handshake, headers, new StompSessionHandlerAdapter() {})
                .get(5, TimeUnit.SECONDS);
    }

    private BlockingQueue<String> subscribe(StompSession session, String destination) throws Exception {
        BlockingQueue<String> received = new LinkedBlockingQueue<>();
        session.subscribe(destination, new StompFrameHandler() {
            @Override public Type getPayloadType(StompHeaders headers) { return byte[].class; }
            @Override public void handleFrame(StompHeaders headers, Object payload) {
                received.add(new String((byte[]) payload, StandardCharsets.UTF_8));
            }
        });
        Thread.sleep(300);
        return received;
    }

    @Test
    void eachVisitorSeesOnlyTheirOwnEvents() throws Exception {
        UUID op = operator();
        ticketing.updateCounter(op, counter1, true, null);
        UUID queue = ticketing.openTodayQueue(adminId, serviceId).id();
        UUID owner = visitor();
        join(owner, queue);

        BlockingQueue<String> mine = subscribe(connect(owner), "/user/queue/tickets");
        BlockingQueue<String> theirs = subscribe(connect(visitor()), "/user/queue/tickets");
        BlockingQueue<String> board = subscribe(connect(null), "/topic/queues/" + queue + "/board");
        long start = System.nanoTime();
        call(op, counter1);

        String event = mine.poll(5, TimeUnit.SECONDS);
        assertNotNull(event);
        assertTrue(event.contains("CALLED"));
        String hint = board.poll(5, TimeUnit.SECONDS);
        assertNotNull(hint);
        assertFalse(hint.contains(owner.toString()));
        assertTrue(TimeUnit.NANOSECONDS.toSeconds(System.nanoTime() - start) < 5);
        assertNull(theirs.poll(500, TimeUnit.MILLISECONDS));
    }

    @Test
    void forbiddenSubscriptionsAndSendsEndTheConnection() throws Exception {
        UUID owner = visitor();
        for (String destination : new String[] {"/user/queue/tickets", "/user/" + owner + "/queue/tickets", "/queue/tickets", "/topic/**"}) {
            StompSession anonymous = connect(null);
            subscribe(anonymous, destination);
            assertFalse(anonymous.isConnected(), destination);
        }
        StompSession sender = connect(owner);
        sender.send("/topic/queues/" + UUID.randomUUID() + "/board", "fake".getBytes(StandardCharsets.UTF_8));
        Thread.sleep(300);
        assertFalse(sender.isConnected());
    }

    @Test
    void rolledBackTransactionPublishesNothing() throws Exception {
        UUID queue = ticketing.openTodayQueue(adminId, serviceId).id();
        BlockingQueue<String> board = subscribe(connect(null), "/topic/queues/" + queue + "/board");
        TransactionTemplate tx = new TransactionTemplate(transactions);
        tx.executeWithoutResult(status -> {
            events.publishEvent(new QueueChangedEvent(queue, 98, null, null));
            status.setRollbackOnly();
        });
        assertNull(board.poll(700, TimeUnit.MILLISECONDS));
        tx.executeWithoutResult(status -> events.publishEvent(new QueueChangedEvent(queue, 99, null, null)));
        assertTrue(board.poll(5, TimeUnit.SECONDS).contains("99"));
    }
}
