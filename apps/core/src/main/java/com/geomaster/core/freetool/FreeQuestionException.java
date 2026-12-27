package com.geomaster.core.freetool;

import java.math.BigDecimal;

/**
 * No usable question came back (free-tool REQ-5, REQ-8). {@code reason} is stored with the failed check;
 * {@code costChf} is what the calls cost anyway (REQ-12).
 */
public final class FreeQuestionException extends RuntimeException {

    /** The model could not tell what the business is. */
    public static final String UNKNOWN_BUSINESS = "unknown_business";
    /** Provider failure, refusal or output that does not follow the rules. */
    public static final String QUESTION_FAILED = "question_failed";

    private final String reason;
    private final BigDecimal costChf;

    FreeQuestionException(String reason, String message, BigDecimal costChf, Throwable cause) {
        super(message, cause);
        this.reason = reason;
        this.costChf = costChf;
    }

    public String reason() {
        return reason;
    }

    public BigDecimal costChf() {
        return costChf;
    }
}
