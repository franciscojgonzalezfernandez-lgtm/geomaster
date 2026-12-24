package com.geomaster.core.notifications;

import java.util.UUID;

/** Asks for one notification to be composed and sent (notifications REQ-12: only its id leaves core). */
public interface NotificationSender {

    enum Result { SENT, GONE, RETRY }

    /** {@code error} says why a delivery must be retried; null otherwise. */
    record Outcome(Result result, String error) {
        static Outcome sent() {
            return new Outcome(Result.SENT, null);
        }

        static Outcome gone() {
            return new Outcome(Result.GONE, null);
        }

        static Outcome retry(String error) {
            return new Outcome(Result.RETRY, error);
        }
    }

    Outcome send(UUID notificationId);
}
