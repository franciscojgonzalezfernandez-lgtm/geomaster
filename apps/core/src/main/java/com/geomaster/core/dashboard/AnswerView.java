package com.geomaster.core.dashboard;

import com.fasterxml.jackson.annotation.JsonInclude;
import io.swagger.v3.oas.annotations.media.Schema;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

/**
 * One literal answer behind the dashboard's figures (dashboard REQ-1..REQ-3). Every number in the
 * Overview drills down to a list of these.
 */
public record AnswerView(
        UUID unitId,
        UUID scanId,
        UUID promptId,
        @Schema(description = "The prompt text exactly as asked (its version at scan time)") String promptText,
        @Schema(allowableValues = {"reviews", "pricing", "use_cases", "alternatives", "how_to", "comparison"}) String topic,
        @Schema(allowableValues = {"openai", "gemini", "claude"}) String engine,
        String model,
        String modelVersion,
        @Schema(allowableValues = {"en", "de", "fr", "es"}) String locale,
        int sample,
        String answerText,
        OffsetDateTime answeredAt,
        boolean cacheHit,
        @Schema(allowableValues = {"done", "failed", "pending"}) String extraction,
        List<AnswerMention> mentions,
        List<AnswerCitation> citations,
        @JsonInclude(JsonInclude.Include.NON_NULL)
        @Schema(description = "Google Search Suggestions HTML; only on Gemini answers that have it (FR-SCN-07). Render only in a sandboxed iframe",
                requiredMode = Schema.RequiredMode.NOT_REQUIRED)
        String searchSuggestionsHtml,
        @Schema(description = "A Gemini answer used search but no suggestions were stored")
        boolean searchSuggestionsMissing) {

    public record AnswerMention(
            @Schema(description = "Null for an untracked brand") UUID brandId,
            String name,
            @Schema(allowableValues = {"own", "competitor", "untracked"}) String kind,
            int position,
            @Schema(allowableValues = {"positive", "neutral", "negative"}) String sentiment,
            boolean recommended,
            String evidence) {
    }

    public record AnswerCitation(String url, String title, String domain,
                           @Schema(allowableValues = {"own", "competitor", "third_party"}) String kind) {
    }

    /** A page of answers; {@code nextCursor} is null on the last page. */
    public record AnswerPage(List<AnswerView> items, String nextCursor) {
    }
}
