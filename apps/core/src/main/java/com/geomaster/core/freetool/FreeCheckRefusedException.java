package com.geomaster.core.freetool;

/** No check was started (free-tool REQ-10, REQ-11, REQ-13). {@code reason} is a stable code the web translates. */
public final class FreeCheckRefusedException extends RuntimeException {

    private final String reason;

    FreeCheckRefusedException(String reason) {
        super("free check refused: " + reason);
        this.reason = reason;
    }

    public String reason() {
        return reason;
    }

    /** Whether waiting helps: the caps reset within a day. */
    public boolean limit() {
        return reason.endsWith("_limit");
    }
}
