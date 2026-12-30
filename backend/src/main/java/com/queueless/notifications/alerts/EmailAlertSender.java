package com.queueless.notifications.alerts;

/** Sends to an email address. Implement this to use a provider other than Brevo. */
public interface EmailAlertSender extends AlertSender<String> {}
