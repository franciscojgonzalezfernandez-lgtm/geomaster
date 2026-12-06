package com.geomaster.core.rag;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** Ranking, fusion and metrics of the retrieval eval (artifacts T2, REQ-8). */
class RetrievalScorerTest {

    static final List<RetrievalScorer.Doc> DOCS = List.of(
            new RetrievalScorer.Doc("price-de", "de", "Preise Privatstunde CHF 111", new float[] {1, 0}),
            new RetrievalScorer.Doc("cancel-de", "de", "Stornierung bei Lawinengefahr", new float[] {0, 1}),
            new RetrievalScorer.Doc("price-en", "en", "Prices private lesson CHF 111", new float[] {1, 0.1f}));

    private static RetrievalScorer.Query query(String filter, String text, float... v) {
        return new RetrievalScorer.Query("q", "de", filter, text, Set.of("price-de"), v);
    }

    @Test
    void vectorRankingRespectsTheLocaleFilter() {
        assertEquals(List.of("price-de", "cancel-de"), RetrievalScorer.vectorRank(query("de", "x", 1, 0), DOCS));
        assertEquals(List.of("price-de", "price-en", "cancel-de"), RetrievalScorer.vectorRank(query(null, "x", 1, 0), DOCS));
    }

    @Test
    void lexicalRankingKeepsOnlyMatchingDocs() {
        assertEquals(List.of("cancel-de"), RetrievalScorer.lexicalRank(query("de", "Lawinengefahr?", 0, 0), DOCS));
    }

    @Test
    void rrfRewardsAgreement() {
        assertEquals(List.of("b", "a", "c"), RetrievalScorer.rrf(List.of(List.of("a", "b"), List.of("b", "c"))));
    }

    @Test
    void recallAndReciprocalRank() {
        Set<String> rel = Set.of("b", "z");
        assertEquals(0.5, RetrievalScorer.recall(List.of("a", "b", "c"), rel, 8));
        assertEquals(0.0, RetrievalScorer.recall(List.of("a", "c", "d", "b"), rel, 3));
        assertEquals(0.5, RetrievalScorer.reciprocalRank(List.of("a", "b"), rel));
        var s = RetrievalScorer.score(List.of(query("de", "x", 1, 0)), q -> RetrievalScorer.vectorRank(q, DOCS));
        assertEquals(1.0, s.recallAt8());
        assertEquals(1.0, s.mrr());
    }
}
