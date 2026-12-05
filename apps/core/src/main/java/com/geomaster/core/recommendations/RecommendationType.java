package com.geomaster.core.recommendations;

/** The recommendation types of FR-REC-02 with the effort each implies (recommendations design). */
public enum RecommendationType {
    ENTER_CITED_SOURCES("enter_cited_sources", Level.HIGH),
    CLOSE_COMPETITOR_GAP("close_competitor_gap", Level.HIGH),
    CREATE_FAQ("create_faq", Level.MEDIUM),
    COMPARISON_CONTENT("comparison_content", Level.HIGH),
    AMPLIFY_POSITIVE("amplify_positive", Level.LOW),
    INCREASE_PROMINENCE("increase_prominence", Level.MEDIUM),
    INCREASE_VISIBILITY("increase_visibility", Level.HIGH),
    QUOTE_BLOCK("quote_block", Level.LOW),
    TRACK_EMERGING_COMPETITOR("track_emerging_competitor", Level.LOW),
    TECHNICAL("technical", Level.MEDIUM);

    public enum Level { LOW, MEDIUM, HIGH }

    private final String id;
    private final Level effort;

    RecommendationType(String id, Level effort) {
        this.id = id;
        this.effort = effort;
    }

    public String id() {
        return id;
    }

    public Level effort() {
        return effort;
    }
}
