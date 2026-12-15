package com.geomaster.core.rag;

import com.geomaster.core.providers.CostCalculator;
import com.geomaster.core.providers.EmbeddingProvider;
import com.geomaster.core.providers.ProvidersProperties;
import com.geomaster.core.score.ScoreTestSupport;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Hybrid retrieval over a real Postgres with pgvector (artifacts T5; REQ-7, REQ-20). */
class HybridRetrieverTest extends ScoreTestSupport {

    static final String MODEL = "text-embedding-3-small";

    int pages;

    @BeforeEach
    void noChunks() {
        pages = 0;
    }

    /** A unit vector at {@code degrees} from the query vector (cosine = cos(degrees)). */
    static float[] at(double degrees) {
        float[] v = new float[RagProperties.COLUMN_DIMENSIONS];
        v[0] = (float) Math.cos(Math.toRadians(degrees));
        v[1] = (float) Math.sin(Math.toRadians(degrees));
        return v;
    }

    HybridRetriever retriever(boolean fallback) {
        EmbeddingProvider provider = new EmbeddingProvider() {
            public String model() { return MODEL; }
            public int dimensions() { return RagProperties.COLUMN_DIMENSIONS; }
            public EmbeddingResult embed(List<String> texts, Purpose purpose) {
                return new EmbeddingResult(List.of(at(0)), MODEL, 10, Duration.ofMillis(1));
            }
        };
        RagProperties rag = new RagProperties(true, null, null, null, 4, null, null, MODEL, null, EmbeddingsTest.PRICES);
        CostCalculator costs = new CostCalculator(new ProvidersProperties(new BigDecimal("0.80"), Map.of()));
        return new HybridRetriever(new Embeddings(provider, rag, costs, db), db, MODEL, 4, fallback);
    }

    /** One indexed page with one chunk; returns the chunk id. */
    UUID chunk(UUID account, UUID proj, String kind, String locale, String text, double degrees, String model) {
        UUID page = db.sql("""
                INSERT INTO index_page (account_id, project_id, url, kind, locale, status, fetched_at)
                VALUES (:a, :p, :u, :k, :l, 'indexed', now()) RETURNING id
                """).param("a", account).param("p", proj).param("u", "https://site.ch/p" + (++pages) + "-" + UUID.randomUUID())
                .param("k", kind).param("l", locale).query(UUID.class).single();
        return db.sql("""
                INSERT INTO rag_chunk (account_id, project_id, page_id, locale, ord, heading, text, embedding, embedding_model)
                VALUES (:a, :p, :pg, :l, 0, 'h', :t, CAST(:e AS vector), :m) RETURNING id
                """).param("a", account).param("p", proj).param("pg", page).param("l", locale).param("t", text)
                .param("e", IndexRepository.vector(at(degrees))).param("m", model).query(UUID.class).single();
    }

    UUID chunk(String kind, String locale, String text, double degrees) {
        return chunk(s.accountId(), project, kind, locale, text, degrees, MODEL);
    }

    List<UUID> ids(HybridRetriever.Retrieval r) {
        return r.chunks().stream().map(HybridRetriever.RetrievedChunk::id).toList();
    }

    @Test
    void fusesMeaningAndWordsWithinTheProjectAndLanguage() {
        UUID near = chunk("own", "de", "Willkommen in der Schule am Berg.", 5);
        UUID words = chunk("cited", "de", "Die Snowboardkurse für Kinder kosten wenig.", 80); // far, but matches the words
        UUID other = chunk("own", "en", "Snowboard lessons for kids.", 1);              // other language
        for (int i = 0; i < 6; i++) {
            chunk("cited", "de", "Wetter und Lawinen am Wochenende " + i, 20 + i);
        }
        var r = retriever(true).retrieve(s.accountId(), project, "de", "Was kostet ein Snowboardkurs für Kinder?");
        assertFalse(r.crossLanguage());
        assertEquals(4, r.chunks().size());
        // "Snowboardkurse"/"Snowboardkurs", "Kinder": a stemmed word match lifts a far chunk to the top.
        assertEquals(words, r.chunks().getFirst().id());
        assertEquals(near, r.chunks().get(1).id());
        assertFalse(ids(r).contains(other));
        assertTrue(r.chunks().getFirst().url().startsWith("https://site.ch/"));
        assertEquals(1, db.sql("SELECT count(*) FROM rag_embedding_call WHERE project_id = :p AND purpose = 'query'")
                .param("p", project).query(Integer.class).single());
    }

    @Test
    void keepsTwoOwnChunksEvenWhenCitedPagesRankHigher() {
        for (int i = 0; i < 40; i++) { // more than both candidate lists hold
            chunk("cited", "de", "Fremde Seite über Pisten " + i, i * 0.5);
        }
        UUID a = chunk("own", "de", "Unsere Schule", 60);
        UUID b = chunk("own", "de", "Unsere Lehrer", 70);
        chunk("own", "de", "Impressum", 85);
        var r = retriever(true).retrieve(s.accountId(), project, "de", "Pisten");
        assertEquals(4, r.chunks().size());
        assertEquals(2, r.chunks().stream().filter(HybridRetriever.RetrievedChunk::own).count());
        assertTrue(ids(r).containsAll(List.of(a, b)));
    }

    @Test
    void neverReturnsAnotherAccountsChunks() throws Exception {
        Session other = signIn();
        UUID otherProject = idOf(createProject(other, "{\"domain\":\"other-school.ch\",\"languages\":[\"de\"],\"country\":\"CH\"}")
                .andExpect(status().isCreated()));
        chunk(other.accountId(), otherProject, "own", "de", "Snowboardkurs Kinder", 0, MODEL);
        UUID mine = chunk("own", "de", "Unsere Schule", 40);
        var r = retriever(true).retrieve(s.accountId(), project, "de", "Snowboardkurs Kinder");
        assertEquals(List.of(mine), ids(r));
        assertThrows(RuntimeException.class, () -> chunk(s.accountId(), otherProject, "own", "de", "x", 0, MODEL),
                "a chunk cannot point at another account's project");
    }

    @Test
    void fallsBackToMeaningAcrossLanguagesWhenTheLanguageHasNoOwnPages() {
        UUID ownDe = chunk("own", "de", "Kurse für Kinder", 10);
        UUID ownEs = chunk("own", "es", "Cursos para niños", 15);
        UUID citedFr = chunk("cited", "fr", "Cours de snowboard pour enfants", 30);
        var r = retriever(true).retrieve(s.accountId(), project, "fr", "Cours de snowboard pour enfants");
        assertTrue(r.crossLanguage());
        assertEquals(List.of(ownDe, ownEs, citedFr), ids(r));

        var strict = retriever(false).retrieve(s.accountId(), project, "fr", "Cours de snowboard pour enfants");
        assertFalse(strict.crossLanguage());
        assertEquals(List.of(citedFr), ids(strict));
    }

    @Test
    void ignoresVectorsOfAnotherEmbeddingModel() {
        UUID stale = chunk(s.accountId(), project, "own", "de", "Alte Seite", 0, "text-embedding-3-large");
        UUID current = chunk("own", "de", "Neue Seite", 30);
        var r = retriever(false).retrieve(s.accountId(), project, "de", "Preise");
        assertEquals(List.of(current), ids(r));
        assertFalse(ids(r).contains(stale));
    }

    @Test
    void rejectsAnUnknownLanguageOrAnEmptyQuery() {
        assertThrows(IllegalArgumentException.class, () -> retriever(true).retrieve(s.accountId(), project, "it", "x"));
        assertThrows(IllegalArgumentException.class, () -> retriever(true).retrieve(s.accountId(), project, "de", " "));
    }

    @Test
    void fusionAddsReciprocalRanks() {
        var a = new HybridRetriever.RetrievedChunk(new UUID(0, 1), null, "u", "own", "de", null, "a", 0);
        var b = new HybridRetriever.RetrievedChunk(new UUID(0, 2), null, "u", "cited", "de", null, "b", 0);
        var fused = HybridRetriever.fuse(List.of(List.of(a, b), List.of(b)));
        assertEquals(List.of(b.id(), a.id()), fused.stream().map(HybridRetriever.RetrievedChunk::id).toList());
        assertEquals(1.0 / 62 + 1.0 / 61, fused.getFirst().score(), 1e-12);
    }
}
