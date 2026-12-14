package com.geomaster.core.providers;

/**
 * A provider call failed. {@link #retryable()} drives the queue: timeouts, 429 and 5xx back off and
 * retry (FR-SCN-05); anything else fails the unit immediately.
 */
public final class ProviderException extends RuntimeException {

    private final boolean retryable;
    private final boolean outOfCredit;

    public ProviderException(String message, boolean retryable, Throwable cause) {
        this(message, retryable, false, cause);
    }

    private ProviderException(String message, boolean retryable, boolean outOfCredit, Throwable cause) {
        super(message, cause);
        this.retryable = retryable;
        this.outOfCredit = outOfCredit;
    }

    /**
     * Our account with the provider has no credit left. Never retryable within a scan: it heals only
     * when the owner tops the account up, so the repairer waits for proof of that (scan-engine REQ-22).
     */
    public static ProviderException outOfCredit(String message, Throwable cause) {
        return new ProviderException(message, false, true, cause);
    }

    public boolean retryable() {
        return retryable;
    }

    public boolean outOfCredit() {
        return outOfCredit;
    }

    /** Classify an HTTP status from a provider. */
    public static ProviderException fromStatus(int status, String message, Throwable cause) {
        boolean retry = status == 408 || status == 429 || status >= 500;
        return new ProviderException("HTTP " + status + ": " + message, retry, cause);
    }
}
