package com.geomaster.core.artifacts;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/** Beta artifact types (FR-ART-01) and which recommendation types offer each (artifacts design table). */
public enum ArtifactType {
    BRIEF("brief"),
    FAQ("faq"),
    SCHEMA("schema");

    private static final Map<String, Set<ArtifactType>> BY_RECOMMENDATION = Map.of(
            "create_faq", Set.of(FAQ, SCHEMA),
            "comparison_content", Set.of(BRIEF),
            "close_competitor_gap", Set.of(BRIEF),
            "enter_cited_sources", Set.of(BRIEF),
            "increase_visibility", Set.of(BRIEF),
            "increase_prominence", Set.of(BRIEF),
            "quote_block", Set.of(BRIEF, FAQ),
            "amplify_positive", Set.of(BRIEF, FAQ),
            "technical", Set.of(SCHEMA));

    /** The JSON-LD types a schema artifact should use for a recommendation type (a hint to the model). */
    private static final Map<String, List<String>> SCHEMA_HINTS = Map.of(
            "create_faq", List.of("FAQPage"),
            "technical", List.of("Organization", "LocalBusiness"));

    private final String id;

    ArtifactType(String id) {
        this.id = id;
    }

    public String id() {
        return id;
    }

    public static Optional<ArtifactType> of(String id) {
        for (ArtifactType t : values()) {
            if (t.id.equals(id)) {
                return Optional.of(t);
            }
        }
        return Optional.empty();
    }

    /** Types the recommendation offers; empty for {@code track_emerging_competitor} and unknown types. */
    public static Set<ArtifactType> allowedFor(String recommendationType) {
        return BY_RECOMMENDATION.getOrDefault(recommendationType, Set.of());
    }

    public static List<String> schemaHint(String recommendationType) {
        return SCHEMA_HINTS.getOrDefault(recommendationType, List.of("Organization", "LocalBusiness"));
    }
}
