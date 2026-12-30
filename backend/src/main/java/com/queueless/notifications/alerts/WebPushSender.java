package com.queueless.notifications.alerts;

import com.nimbusds.jose.JOSEException;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.ECDSASigner;
import com.nimbusds.jose.jwk.Curve;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import tools.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.interfaces.ECPrivateKey;
import java.time.Clock;
import java.time.Duration;
import java.util.Base64;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.Map;

/** Free phone alerts through the browser's own push service. Off while a VAPID value is blank. */
@Component
public class WebPushSender implements AlertSender<WebPushSender.Subscription> {

    public record Subscription(String endpoint, String p256dh, String auth) {}

    private static final Logger log = LoggerFactory.getLogger(WebPushSender.class);

    private final HttpClient http = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(5))
            .followRedirects(HttpClient.Redirect.NEVER)
            .build();
    private final ObjectMapper objectMapper;
    private final PushEndpointPolicy endpointPolicy;
    private final Clock clock;
    private final String publicKey;
    private final ECPrivateKey privateKey;
    private final String subject;

    public WebPushSender(
            ObjectMapper objectMapper,
            PushEndpointPolicy endpointPolicy,
            Clock clock,
            @Value("${app.alerts.push.vapid-public-key:}") String publicKey,
            @Value("${app.alerts.push.vapid-private-key:}") String privateKey,
            @Value("${app.alerts.push.vapid-subject:}") String subject) {
        this.objectMapper = objectMapper;
        this.endpointPolicy = endpointPolicy;
        this.clock = clock;
        this.publicKey = publicKey.trim();
        this.subject = subject.trim();
        if (this.publicKey.isEmpty() || privateKey.isBlank() || this.subject.isEmpty()) {
            this.privateKey = null;
            return;
        }
        try {
            WebPushCrypto.publicKey(decode(this.publicKey));
            this.privateKey = WebPushCrypto.privateKey(decode(privateKey.trim()));
        } catch (GeneralSecurityException | IllegalArgumentException ex) {
            throw new IllegalStateException("VAPID_PUBLIC_KEY / VAPID_PRIVATE_KEY are not valid; run scripts/generate-keys.mjs");
        }
    }

    @Override
    public boolean isConfigured() {
        return privateKey != null;
    }

    public String publicKey() {
        return isConfigured() ? publicKey : null;
    }

    @Override
    public Result send(Subscription to, Message message) {
        if (!endpointPolicy.isAllowed(to.endpoint())) {
            return Result.REJECTED;
        }
        try {
            URI endpoint = URI.create(to.endpoint());
            Map<String, String> content = new LinkedHashMap<>();
            content.put("title", message.title());
            content.put("body", message.body());
            content.put("url", message.url());
            byte[] body = WebPushCrypto.encrypt(
                    objectMapper.writeValueAsString(content).getBytes(StandardCharsets.UTF_8),
                    decode(to.p256dh()), decode(to.auth()));
            HttpRequest request = HttpRequest.newBuilder(endpoint)
                    .timeout(Duration.ofSeconds(10))
                    .header("Authorization", "vapid t=" + vapidToken(endpoint) + ", k=" + publicKey)
                    .header("Content-Encoding", "aes128gcm")
                    .header("Content-Type", "application/octet-stream")
                    .header("TTL", "600")
                    .header("Urgency", "high")
                    .POST(HttpRequest.BodyPublishers.ofByteArray(body))
                    .build();
            int status = http.send(request, HttpResponse.BodyHandlers.discarding()).statusCode();
            if (status / 100 == 2) {
                return Result.SENT;
            }
            log.warn("Push service answered {}", status);
            if (status == 404 || status == 410) {
                return Result.GONE;
            }
            return status == 429 || status >= 500 ? Result.RETRY : Result.REJECTED;
        } catch (IOException ex) {
            log.warn("Push service unreachable: {}", ex.getClass().getSimpleName());
            return Result.RETRY;
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            return Result.RETRY;
        } catch (GeneralSecurityException | JOSEException | IllegalArgumentException ex) {
            log.warn("Push message could not be prepared: {}", ex.getClass().getSimpleName());
            return Result.REJECTED;
        }
    }

    private String vapidToken(URI endpoint) throws JOSEException {
        String origin = endpoint.getScheme() + "://" + endpoint.getRawAuthority();
        SignedJWT jwt = new SignedJWT(
                new JWSHeader.Builder(JWSAlgorithm.ES256).build(),
                new JWTClaimsSet.Builder()
                        .audience(origin)
                        .expirationTime(Date.from(clock.instant().plus(Duration.ofHours(12))))
                        .subject(subject)
                        .build());
        jwt.sign(new ECDSASigner(privateKey, Curve.P_256));
        return jwt.serialize();
    }

    static byte[] decode(String base64Url) {
        return Base64.getUrlDecoder().decode(base64Url);
    }
}
