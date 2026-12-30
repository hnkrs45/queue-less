package com.queueless.notifications.alerts;

import org.springframework.stereotype.Component;

import java.net.URI;
import java.util.List;
import java.util.Locale;

/**
 * The browser tells us which address to post alerts to, so a hostile client could name any address.
 * Only the push services that browsers really use are accepted.
 */
@Component
public class PushEndpointPolicy {

    private static final List<String> HOSTS = List.of("fcm.googleapis.com", "updates.push.services.mozilla.com");
    private static final List<String> SUFFIXES = List.of(".push.apple.com", ".notify.windows.com", ".push.services.mozilla.com");

    public boolean isAllowed(String endpoint) {
        try {
            URI uri = URI.create(endpoint);
            if (!"https".equalsIgnoreCase(uri.getScheme()) || uri.getHost() == null
                    || uri.getUserInfo() != null || (uri.getPort() != -1 && uri.getPort() != 443)) {
                return false;
            }
            String host = uri.getHost().toLowerCase(Locale.ROOT);
            return HOSTS.contains(host) || SUFFIXES.stream().anyMatch(host::endsWith);
        } catch (IllegalArgumentException ex) {
            return false;
        }
    }
}
