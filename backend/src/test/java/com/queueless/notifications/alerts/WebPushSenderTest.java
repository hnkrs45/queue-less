package com.queueless.notifications.alerts;

import com.nimbusds.jose.crypto.ECDSAVerifier;
import com.nimbusds.jwt.SignedJWT;
import com.queueless.notifications.alerts.AlertSender.Message;
import com.queueless.notifications.alerts.AlertSender.Result;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

import java.net.InetSocketAddress;
import java.time.Clock;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class WebPushSenderTest {

    // The published example keys from RFC 8291, not real credentials.
    private static final String PUBLIC = "BP4z9KsN6nGRTbVYI_c7VJSPQTBtkgcy27mlmlMoZIIgDll6e3vCYLocInmYWAmS6TlzAC8wEqKK6PBru3jl7A8";
    private static final String PRIVATE = "yfWPiYE-n46HLnH0KqZOF1fJJU3MYrct3AELtAQ-oRw";
    private static final String BROWSER = "BCVxsr7N_eNgVRqvHtD0zTZsEc6-VV-JvLexhqUzORcxaOzi6-AYWXvTBHm4bjyPjs7Vd8pZGH6SRpkNtoIAiw4";

    @Test
    void signsEachMessageAndUnderstandsTheAnswer() throws Exception {
        AtomicReference<HttpExchange> seen = new AtomicReference<>();
        AtomicInteger answer = new AtomicInteger(201);
        HttpServer service = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        service.createContext("/", exchange -> {
            exchange.getRequestBody().readAllBytes();
            seen.set(exchange);
            exchange.sendResponseHeaders(answer.get(), -1);
            exchange.close();
        });
        service.start();
        try {
            PushEndpointPolicy anywhere = mock(PushEndpointPolicy.class);
            when(anywhere.isAllowed(anyString())).thenReturn(true);
            WebPushSender sender = new WebPushSender(
                    JsonMapper.builder().build(), anywhere, Clock.systemUTC(), PUBLIC, PRIVATE, "mailto:desk@test.local");
            String origin = "http://127.0.0.1:" + service.getAddress().getPort();
            var device = new WebPushSender.Subscription(origin + "/device", BROWSER, "BTBZMqHH6r4Tts7J_aSIgg");
            Message message = new Message("DOC-001: it is your turn", "Go to Counter 1.", "https://example.test/tickets/1");

            assertEquals(Result.SENT, sender.send(device, message));
            var headers = seen.get().getRequestHeaders();
            assertEquals("aes128gcm", headers.getFirst("Content-Encoding"));
            assertEquals("high", headers.getFirst("Urgency"));
            String authorization = headers.getFirst("Authorization");
            assertTrue(authorization.endsWith(", k=" + PUBLIC));
            SignedJWT token = SignedJWT.parse(authorization.substring("vapid t=".length(), authorization.indexOf(',')));
            assertTrue(token.verify(new ECDSAVerifier(WebPushCrypto.publicKey(WebPushSender.decode(PUBLIC)))));
            assertEquals(origin, token.getJWTClaimsSet().getAudience().getFirst());

            answer.set(410);
            assertEquals(Result.GONE, sender.send(device, message));
            answer.set(503);
            assertEquals(Result.RETRY, sender.send(device, message));
            answer.set(403);
            assertEquals(Result.REJECTED, sender.send(device, message));
        } finally {
            service.stop(0);
        }
    }

    @Test
    void staysOffWithoutKeys() {
        assertFalse(new WebPushSender(JsonMapper.builder().build(), new PushEndpointPolicy(), Clock.systemUTC(), "", "", "").isConfigured());
    }
}
