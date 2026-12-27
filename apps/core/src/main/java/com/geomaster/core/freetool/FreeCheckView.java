package com.geomaster.core.freetool;

import io.swagger.v3.oas.annotations.media.Schema;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * An anonymous check as its result page shows it (free-tool REQ-6, REQ-8). Fields fill in as the check
 * advances; {@code answer} and {@code brands} are set once it is done.
 */
@Schema(name = "FreeCheck")
public record FreeCheckView(
        UUID id,
        String domain,
        @Schema(allowableValues = {"openai", "gemini", "claude"}) String engine,
        @Schema(allowableValues = {"en", "de", "fr", "es"}) String locale,
        String country,
        @Schema(allowableValues = {"queued", "running", "done", "failed"}) String status,
        @Schema(nullable = true, description = "Why it failed: unknown_business, question_failed, engine_failed, extraction_failed, timeout or internal")
        String failReason,
        @Schema(nullable = true) String brand,
        @Schema(nullable = true) String category,
        @Schema(nullable = true) String question,
        @Schema(nullable = true) Answer answer,
        @Schema(description = "Brands the answer names, in order of appearance") List<Brand> brands,
        Instant createdAt) {

    @Schema(name = "FreeCheckAnswer")
    public record Answer(String text, List<Citation> citations,
                         @Schema(nullable = true, description = "Google Search Suggestions, to show next to a Gemini answer")
                         String searchSuggestionsHtml) {}

    @Schema(name = "FreeCheckCitation")
    public record Citation(String url, @Schema(nullable = true) String title, String domain) {}

    @Schema(name = "FreeCheckBrand")
    public record Brand(String name, int position, @Schema(description = "The visitor's brand") boolean own) {}
}
