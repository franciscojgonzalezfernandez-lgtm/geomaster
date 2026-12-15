package com.geomaster.core.artifacts;

import io.swagger.v3.oas.annotations.media.Schema;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Artifacts API shapes (artifacts design, API). Names start with {@code Artifact} for unique schema names. */
public final class ArtifactViews {

    private ArtifactViews() {}

    public record ArtifactCreate(@Schema(allowableValues = {"brief", "faq", "schema"}) String type) {
    }

    /** {@code editedContent} null removes the edit and shows the generated version again. */
    public record ArtifactEdit(@Schema(description = "The user's version, same shape as content") Map<String, Object> editedContent) {
    }

    public record ArtifactSummary(
            UUID id,
            UUID recommendationId,
            @Schema(allowableValues = {"brief", "faq", "schema"}) String type,
            @Schema(allowableValues = {"en", "de", "fr", "es"}) String locale,
            int version,
            @Schema(allowableValues = {"generating", "ready", "failed"}) String status,
            @Schema(description = "Why it failed: invalid_output, ungrounded, refusal, provider_error, max_attempts")
            String reason,
            boolean edited,
            OffsetDateTime createdAt,
            OffsetDateTime finishedAt) {
    }

    /**
     * @param remainingThisMonth null when the plan has no monthly limit
     * @param allowedTypes the types this recommendation offers (REQ-21)
     */
    public record ArtifactList(List<ArtifactSummary> items, List<String> allowedTypes, Integer perMonth,
                               Integer remainingThisMonth) {
    }

    /** A page passage or answer quote the artifact names (REQ-16); {@code url} is null for answer quotes. */
    public record ArtifactSource(
            String id,
            @Schema(allowableValues = {"own", "cited", "answer"}) String kind,
            String url,
            String excerpt) {
    }

    public record ArtifactDetail(
            ArtifactSummary summary,
            @Schema(description = "As generated; per type: brief, faq or schema (jsonld string)") Map<String, Object> content,
            Map<String, Object> editedContent,
            List<ArtifactSource> sources,
            String model,
            BigDecimal costChf) {
    }
}
