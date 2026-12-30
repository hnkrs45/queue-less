package com.queueless.notifications.alerts;

import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.KeyPair;
import java.util.Base64;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class WebPushCryptoTest {

    /** The worked example in RFC 8291, section 5. */
    @Test
    void matchesTheRfc8291Example() throws Exception {
        byte[] serverPublic = b64("BP4z9KsN6nGRTbVYI_c7VJSPQTBtkgcy27mlmlMoZIIgDll6e3vCYLocInmYWAmS6TlzAC8wEqKK6PBru3jl7A8");
        KeyPair server = new KeyPair(
                WebPushCrypto.publicKey(serverPublic),
                WebPushCrypto.privateKey(b64("yfWPiYE-n46HLnH0KqZOF1fJJU3MYrct3AELtAQ-oRw")));
        byte[] body = WebPushCrypto.encrypt(
                "When I grow up, I want to be a watermelon".getBytes(StandardCharsets.UTF_8),
                b64("BCVxsr7N_eNgVRqvHtD0zTZsEc6-VV-JvLexhqUzORcxaOzi6-AYWXvTBHm4bjyPjs7Vd8pZGH6SRpkNtoIAiw4"),
                b64("BTBZMqHH6r4Tts7J_aSIgg"), server, b64("DGv6ra1nlYgDCS1FRnbzlw"));
        assertEquals("DGv6ra1nlYgDCS1FRnbzlwAAEABBBP4z9KsN6nGRTbVYI_c7VJSPQTBtkgcy27mlmlMoZIIgDll6e3vCYLocInmYWAmS6TlzAC8w"
                + "EqKK6PBru3jl7A_yl95bQpu6cVPTpK4Mqgkf1CXztLVBSt2Ks3oZwbuwXPXLWyouBWLVWGNWQexSgSxsj_Qulcy4a-fN",
                Base64.getUrlEncoder().withoutPadding().encodeToString(body));
    }

    @Test
    void rejectsKeysThatAreNotOnTheCurve() {
        byte[] bad = new byte[65];
        bad[0] = 4;
        bad[64] = 1;
        assertThrows(GeneralSecurityException.class, () -> WebPushCrypto.publicKey(bad));
        assertThrows(GeneralSecurityException.class, () -> WebPushCrypto.publicKey(new byte[10]));
    }

    @Test
    void onlyRealPushServicesAreContacted() {
        PushEndpointPolicy policy = new PushEndpointPolicy();
        assertTrue(policy.isAllowed("https://fcm.googleapis.com/fcm/send/abc"));
        assertTrue(policy.isAllowed("https://web.push.apple.com/abc"));
        assertTrue(policy.isAllowed("https://updates.push.services.mozilla.com/wpush/v2/abc"));
        for (String bad : new String[] {
                "http://fcm.googleapis.com/x", "https://169.254.169.254/latest", "https://localhost:8080/x",
                "https://fcm.googleapis.com.evil.test/x", "https://fcm.googleapis.com@evil.test/x",
                "https://evilpush.apple.com/x", "https://fcm.googleapis.com:8443/x", "not a url"}) {
            assertFalse(policy.isAllowed(bad), bad);
        }
    }

    private static byte[] b64(String s) {
        return Base64.getUrlDecoder().decode(s);
    }
}
