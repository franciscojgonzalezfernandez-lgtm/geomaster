package com.geomaster.core.notifications;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.UUID;

/**
 * Posts the notification's id to web, which owns the templates and Resend (ADR-0014): 2xx is sent, 410
 * means there is nothing to send any more, anything else is retried.
 */
final class HttpNotificationSender implements NotificationSender {

    private final HttpClient http;
    private final URI deliver;
    private final Duration timeout;

    HttpNotificationSender(HttpClient http, URI webUrl, Duration timeout) {
        this.http = http;
        this.deliver = webUrl.resolve("/api/notifications/deliver");
        this.timeout = timeout;
    }

    @Override
    public Outcome send(UUID notificationId) {
        HttpRequest req = HttpRequest.newBuilder(deliver)
                .timeout(timeout)
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString("{\"id\":\"" + notificationId + "\"}"))
                .build();
        try {
            int status = http.send(req, HttpResponse.BodyHandlers.discarding()).statusCode();
            if (status >= 200 && status < 300) {
                return Outcome.sent();
            }
            return status == 410 ? Outcome.gone() : Outcome.retry("HTTP " + status);
        } catch (IOException e) {
            return Outcome.retry(e.getClass().getSimpleName());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return Outcome.retry("interrupted");
        }
    }
}
