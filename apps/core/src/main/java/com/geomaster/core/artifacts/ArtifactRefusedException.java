package com.geomaster.core.artifacts;

import org.springframework.http.HttpStatus;

/** A request the artifacts API refuses (artifacts REQ-11, REQ-17..REQ-19); mapped to a problem with a stable code. */
public class ArtifactRefusedException extends RuntimeException {

    public enum Kind {
        /** 403 {@code limit=artifacts}: the month's allowance is used (REQ-17). */
        LIMIT(HttpStatus.FORBIDDEN, "limit", "artifacts"),
        /** 409: this recommendation already has this type being written (REQ-19). */
        ALREADY_GENERATING(HttpStatus.CONFLICT, "reason", "already_generating"),
        /** 409: only a ready artifact can be edited. */
        NOT_READY(HttpStatus.CONFLICT, "reason", "not_ready"),
        /** 422: the recommendation's type does not offer this artifact type. */
        TYPE_NOT_ALLOWED(HttpStatus.UNPROCESSABLE_CONTENT, "reason", "type_not_allowed"),
        /** 503: the budget guard pauses generation (REQ-18). */
        BUDGET_PAUSED(HttpStatus.SERVICE_UNAVAILABLE, "reason", "budget_paused"),
        /** 503: generation is switched off in this environment. */
        DISABLED(HttpStatus.SERVICE_UNAVAILABLE, "reason", "artifacts_disabled");

        private final HttpStatus status;
        private final String property;
        private final String code;

        Kind(HttpStatus status, String property, String code) {
            this.status = status;
            this.property = property;
            this.code = code;
        }

        public HttpStatus status() {
            return status;
        }

        public String property() {
            return property;
        }

        public String code() {
            return code;
        }
    }

    private final Kind kind;

    public ArtifactRefusedException(Kind kind, String message) {
        super(message);
        this.kind = kind;
    }

    public Kind kind() {
        return kind;
    }
}
