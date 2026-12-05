package com.geomaster.core.recommendations;

import io.swagger.v3.oas.annotations.media.Schema;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Response records of the recommendations API (recommendations REQ-20). Every name carries the
 * {@code Recommendation} prefix: springdoc keys schemas by simple name, so a shared name would merge
 * two shapes in the contract.
 */
public final class RecommendationViews {

    private RecommendationViews() {
    }

    @Schema(name = "RecommendationList")
    public record RecommendationList(
            @Schema(allowableValues = {"no_data", "pending", "insufficient_data", "ready"},
                    description = "no_data: no analysed scan; pending: generation not finished; insufficient_data: the window has fewer than 30 answers")
            String state,
            UUID generatedForScanId,
            List<RecommendationSummary> items,
            @Schema(description = "Open or in-progress recommendations beyond the plan's visible cap, not listed")
            int hiddenByPlan,
            @Schema(description = "The plan's visible cap; null when unlimited") Integer visibleLimit,
            @Schema(description = "Whether the plan offers marking done and verification") boolean verification) {
    }

    @Schema(name = "RecommendationSummary")
    public record RecommendationSummary(
            UUID id,
            String key,
            @Schema(allowableValues = {"enter_cited_sources", "close_competitor_gap", "create_faq", "comparison_content",
                    "amplify_positive", "increase_prominence", "increase_visibility", "quote_block",
                    "track_emerging_competitor", "technical"}) String type,
            @Schema(description = "What the action is about: domain, competitor (+ competitorId), topic, engine or brand")
            Map<String, String> target,
            @Schema(allowableValues = {"en", "de", "fr", "es"}) String measurementLocale,
            @Schema(allowableValues = {"open", "in_progress", "done", "verified", "no_impact", "dismissed"}) String status,
            double priority,
            @Schema(allowableValues = {"p1", "p2", "p3"}) String priorityLabel,
            @Schema(allowableValues = {"low", "medium", "high"}) String impact,
            @Schema(allowableValues = {"low", "medium", "high"}) String effort,
            @Schema(allowableValues = {"low", "medium", "high"}) String confidence,
            double pointsLow,
            double pointsHigh,
            int affectedAnswers,
            List<String> engines,
            int scansOpen,
            OffsetDateTime statusChangedAt,
            @Schema(allowableValues = {"model", "template"},
                    description = "template: render title and text from the i18n templates by type and target")
            String textSource,
            @Schema(description = "Language of the text served; null for template text") String textLocale,
            @Schema(description = "Model-written title; null for template text") String title) {
    }

    @Schema(name = "RecommendationDetail")
    public record RecommendationDetail(
            RecommendationSummary summary,
            String whyItMatters,
            String startHere,
            List<String> assumptions,
            List<RecommendationEvidence> evidence,
            List<RecommendationAffectedPrompt> affectedPrompts,
            List<String> citedDomains,
            @Schema(description = "Before/after presence of the affected answers once marked done; null before") RecommendationVerification verification) {
    }

    @Schema(name = "RecommendationVerification")
    public record RecommendationVerification(
            @Schema(allowableValues = {"waiting", "verified", "no_impact"}) String outcome,
            RecommendationPresence before,
            @Schema(description = "Pooled over up to 3 scans analysed after done; null before the first") RecommendationPresence after,
            @Schema(description = "after − before in points; null while waiting") Double diff,
            Double diffLow,
            Double diffHigh,
            int scans,
            OffsetDateTime decidedAt) {
    }

    @Schema(name = "RecommendationPresence")
    public record RecommendationPresence(int hits, int n, Double value, Double low, Double high) {
    }

    @Schema(name = "RecommendationEvidence")
    public record RecommendationEvidence(
            UUID unitId,
            @Schema(description = "Verbatim text of the answer") String quote,
            @Schema(allowableValues = {"model", "excerpt"}) String source,
            @Schema(allowableValues = {"openai", "gemini", "claude"}) String engine,
            String promptText) {
    }

    @Schema(name = "RecommendationAffectedPrompt")
    public record RecommendationAffectedPrompt(
            UUID promptId,
            String text,
            @Schema(allowableValues = {"openai", "gemini", "claude"}) String engine,
            @Schema(allowableValues = {"en", "de", "fr", "es"}) String locale,
            int answers,
            int ownNamed) {
    }

    @Schema(name = "RecommendationStatusChange")
    public record RecommendationStatusChange(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED,
                    allowableValues = {"open", "in_progress", "done", "dismissed"}) String status) {
    }
}
