package com.queueless.notifications.alerts;

/** One way of reaching a visitor away from the page. Add a provider by adding an implementation. */
public interface AlertSender<R> {

    enum Result {
        SENT,
        /** Worth trying again: a timeout, a rate limit or a provider outage. */
        RETRY,
        /** Will never succeed: rejected by the provider. */
        REJECTED,
        /** The address no longer exists, such as an uninstalled browser. */
        GONE
    }

    record Message(String title, String body, String url) {}

    boolean isConfigured();

    Result send(R recipient, Message message);
}
