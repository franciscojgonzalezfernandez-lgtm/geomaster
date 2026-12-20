package com.geomaster.core.budget;

import java.util.UUID;

/**
 * Asked before every scan starts (REQ-18, FR-OPS-02). The policy (pause the free tool, then new Free
 * scans, never paid scans) is {@link ForecastBudgetGuard} (budget-guard-backoffice); {@link AllowAllBudgetGuard}
 * is used when {@code geomaster.budget.enabled=false}.
 */
public interface BudgetGuard {

    Decision allowScan(UUID accountId, String planId);

    /**
     * Asked before the recommendation agent call (recommendations REQ-25). A refusal keeps template
     * text; recommendations themselves are still generated.
     */
    default Decision allowRecommendationWriting(UUID accountId) {
        return Decision.allow();
    }

    /** Asked before a page is read into the RAG index (artifacts design). A refusal defers the page. */
    default Decision allowIndexing(UUID accountId) {
        return Decision.allow();
    }

    /** Asked when an artifact is requested (artifacts REQ-18). A refusal answers 503 {@code reason=budget_paused}. */
    default Decision allowArtifact(UUID accountId) {
        return Decision.allow();
    }

    /** Asked before an anonymous free-tool check (free-tool spec). A refusal answers {@code free_tool_paused}. */
    default Decision allowFreeTool() {
        return Decision.allow();
    }

    /** {@code reason} is a stable code shown to the user when a scan is refused (e.g. {@code free_scans_paused}). */
    record Decision(boolean allowed, String reason) {

        public static Decision allow() {
            return new Decision(true, null);
        }

        public static Decision refuse(String reason) {
            return new Decision(false, reason);
        }
    }
}
