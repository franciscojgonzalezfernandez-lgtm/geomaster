package com.geomaster.core.score;

import io.swagger.v3.oas.annotations.media.Schema;

import java.util.List;
import java.util.UUID;

/**
 * The Prompts view (dashboard REQ-4, REQ-7): per topic the own brand's presence with its interval and
 * the sentiment of its mentions; per prompt and engine the answers, the hits and the brand named first
 * most often. Same window and filters as the score summary; empty before the first analysed scan.
 * Prompts also count their key runs since the window began (scan-engine REQ-27); topics do not.
 */
public record PromptsView(
        @Schema(allowableValues = {"no_data", "scanning", "ready"}) String state,
        UUID windowEndScanId,
        ScoreSummaryView.Filters filters,
        int minAnswers,
        List<TopicView> topics,
        List<PromptRow> prompts) {

    /** Sentiment of the own brand's mentions in a topic, as counts. */
    public record Sentiment(int positive, int neutral, int negative) {
    }

    public record TopicView(
            @Schema(allowableValues = {"reviews", "pricing", "use_cases", "alternatives", "how_to", "comparison"}) String topic,
            int answers,
            ScoreSummaryView.EstimateView presence,
            Sentiment sentiment) {
    }

    /** A brand named first; {@code brandId} is null for a brand the project does not track. */
    public record TopBrand(UUID brandId, String name, @Schema(allowableValues = {"own", "competitor", "untracked"}) String kind) {
    }

    public record EngineRow(
            @Schema(allowableValues = {"openai", "gemini", "claude"}) String engine,
            int answers,
            int hits,
            TopBrand topBrand) {
    }

    public record PromptRow(UUID promptId, String text,
                            @Schema(allowableValues = {"en", "de", "fr", "es"}) String locale,
                            @Schema(allowableValues = {"reviews", "pricing", "use_cases", "alternatives", "how_to", "comparison"}) String topic,
                            List<EngineRow> engines) {
    }
}
