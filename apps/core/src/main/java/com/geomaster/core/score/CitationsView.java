package com.geomaster.core.score;

import io.swagger.v3.oas.annotations.media.Schema;

import java.util.List;
import java.util.UUID;

/**
 * The Cited pages view (dashboard REQ-6): the domains and URLs the answers of the latest window cite,
 * with their class and the answers and engines citing each, ordered by answers (top 50 domains, top 10
 * URLs each). {@code answers} counts the window's answers with data that match the filters.
 */
public record CitationsView(
        @Schema(allowableValues = {"no_data", "scanning", "ready"}) String state,
        UUID windowEndScanId,
        CitationFilters filters,
        int answers,
        int answersWithCitations,
        List<DomainRow> domains) {

    public record CitationFilters(String engine, String locale, String topic,
                          @Schema(allowableValues = {"own", "competitor", "third_party"}) String citationClass) {
    }

    public record UrlRow(String url, int answers) {
    }

    public record DomainRow(String domain,
                            @Schema(allowableValues = {"own", "competitor", "third_party"}) String domainClass,
                            UUID brandId,
                            int answers,
                            List<String> engines,
                            List<UrlRow> urls) {
    }
}
