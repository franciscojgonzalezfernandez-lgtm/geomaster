package com.geomaster.core.audit;

/** A re-run the audit API refuses (web-audit REQ-6); mapped to a problem with {@code reason}. */
public class AuditRefusedException extends RuntimeException {

    private final String reason;

    public AuditRefusedException(String reason, String message) {
        super(message);
        this.reason = reason;
    }

    /** {@code already_active} (409) or {@code too_soon} (429). */
    public String reason() {
        return reason;
    }
}
