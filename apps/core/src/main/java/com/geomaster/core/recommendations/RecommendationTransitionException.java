package com.geomaster.core.recommendations;

/**
 * A status change the lifecycle does not allow (REQ-21) or the plan does not offer (REQ-17). The API
 * maps {@code invalid_transition} to 409 and {@code verification} to 403.
 */
public final class RecommendationTransitionException extends RuntimeException {

    public enum Kind { INVALID_TRANSITION, VERIFICATION }

    private final Kind kind;

    public RecommendationTransitionException(Kind kind, String message) {
        super(message, null, false, false);
        this.kind = kind;
    }

    public Kind kind() {
        return kind;
    }
}
