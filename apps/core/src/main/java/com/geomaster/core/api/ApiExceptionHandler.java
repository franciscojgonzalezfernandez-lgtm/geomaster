package com.geomaster.core.api;

import com.geomaster.core.accounts.ActiveSubscriptionException;
import com.geomaster.core.onboarding.SuggestionsUnavailableException;
import com.geomaster.core.plans.PlanLimitExceededException;
import com.geomaster.core.recommendations.RecommendationTransitionException;
import com.geomaster.core.scan.ScanRefusedException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

/** Maps domain exceptions to RFC 9457 problem responses. */
@RestControllerAdvice
public class ApiExceptionHandler {

    @ExceptionHandler(NotFoundException.class)
    ProblemDetail notFound(NotFoundException e) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.NOT_FOUND, e.getMessage());
    }

    @ExceptionHandler(ForbiddenException.class)
    ProblemDetail forbidden(ForbiddenException e) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.FORBIDDEN, e.getMessage());
    }

    @ExceptionHandler(ActiveSubscriptionException.class)
    ProblemDetail activeSubscription(ActiveSubscriptionException e) {
        ProblemDetail p = ProblemDetail.forStatusAndDetail(HttpStatus.CONFLICT, e.getMessage());
        p.setProperty("reason", "active_subscription");
        return p;
    }

    @ExceptionHandler(InvalidInputException.class)
    ProblemDetail invalid(InvalidInputException e) {
        ProblemDetail p = ProblemDetail.forStatusAndDetail(HttpStatus.UNPROCESSABLE_CONTENT, e.getMessage());
        p.setTitle("Invalid input");
        p.setProperty("field", e.field());
        return p;
    }

    @ExceptionHandler(PlanLimitExceededException.class)
    ProblemDetail planLimit(PlanLimitExceededException e) {
        ProblemDetail p = ProblemDetail.forStatusAndDetail(HttpStatus.UNPROCESSABLE_CONTENT, e.getMessage());
        p.setTitle("Plan limit exceeded");
        p.setProperty("limit", e.limit());
        p.setProperty("allowed", e.allowed());
        p.setProperty("planId", e.planId());
        return p;
    }

    /** REQ-6/REQ-16/REQ-18: the scan was not started; {@code reason} is a stable code the web translates. */
    @ExceptionHandler(RecommendationTransitionException.class)
    ProblemDetail recommendationTransition(RecommendationTransitionException e) {
        boolean plan = e.kind() == RecommendationTransitionException.Kind.VERIFICATION;
        ProblemDetail p = ProblemDetail.forStatusAndDetail(plan ? HttpStatus.FORBIDDEN : HttpStatus.CONFLICT, e.getMessage());
        p.setProperty(plan ? "limit" : "reason", plan ? "verification" : "invalid_transition");
        return p;
    }

    @ExceptionHandler(ScanRefusedException.class)
    ProblemDetail scanRefused(ScanRefusedException e) {
        ProblemDetail p = ProblemDetail.forStatusAndDetail(HttpStatus.CONFLICT, e.getMessage());
        p.setTitle("Scan not started");
        p.setProperty("reason", e.reason().name().toLowerCase(java.util.Locale.ROOT));
        return p;
    }

    /** artifacts REQ-17..REQ-19: a stable {@code limit} or {@code reason} code the web translates. */
    @ExceptionHandler(com.geomaster.core.artifacts.ArtifactRefusedException.class)
    ProblemDetail artifactRefused(com.geomaster.core.artifacts.ArtifactRefusedException e) {
        ProblemDetail p = ProblemDetail.forStatusAndDetail(e.kind().status(), e.getMessage());
        p.setTitle("Artifact not generated");
        p.setProperty(e.kind().property(), e.kind().code());
        return p;
    }

    /** web-audit REQ-6: a re-run is refused while one is active (409) or right after one (429). */
    @ExceptionHandler(com.geomaster.core.audit.AuditRefusedException.class)
    ProblemDetail auditRefused(com.geomaster.core.audit.AuditRefusedException e) {
        HttpStatus status = "too_soon".equals(e.reason()) ? HttpStatus.TOO_MANY_REQUESTS : HttpStatus.CONFLICT;
        ProblemDetail p = ProblemDetail.forStatusAndDetail(status, e.getMessage());
        p.setTitle("Audit not started");
        p.setProperty("reason", e.reason());
        return p;
    }

    /** free-tool REQ-10, REQ-11: a cap resets within a day (429); paused or disabled does not depend on the visitor (409). */
    @ExceptionHandler(com.geomaster.core.freetool.FreeCheckRefusedException.class)
    ProblemDetail freeCheckRefused(com.geomaster.core.freetool.FreeCheckRefusedException e) {
        ProblemDetail p = ProblemDetail.forStatusAndDetail(e.limit() ? HttpStatus.TOO_MANY_REQUESTS : HttpStatus.CONFLICT, e.getMessage());
        p.setTitle("Free check not started");
        p.setProperty("reason", e.reason());
        return p;
    }

    /** onboarding-agent REQ-11: no suggestion could be produced; nothing was stored. */
    @ExceptionHandler(SuggestionsUnavailableException.class)
    ProblemDetail suggestionsUnavailable(SuggestionsUnavailableException e) {
        ProblemDetail p = ProblemDetail.forStatusAndDetail(HttpStatus.SERVICE_UNAVAILABLE, "Prompt suggestions are unavailable right now");
        p.setTitle("Suggestions unavailable");
        p.setProperty("reason", "suggestions_unavailable");
        return p;
    }
}
