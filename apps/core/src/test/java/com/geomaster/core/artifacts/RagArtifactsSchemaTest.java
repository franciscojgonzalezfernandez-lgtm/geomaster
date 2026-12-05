package com.geomaster.core.artifacts;

import com.geomaster.core.score.ScoreTestSupport;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;

import java.util.Collections;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** V13 (artifacts T1): index, chunks with language-aware full text and embeddings, artifacts and their rules. */
class RagArtifactsSchemaTest extends ScoreTestSupport {

    private static String vector(double first) {
        List<String> v = new java.util.ArrayList<>(Collections.nCopies(1536, "0"));
        v.set(0, Double.toString(first));
        v.set(1, "1");
        return "[" + String.join(",", v) + "]";
    }

    private UUID page(UUID account, UUID proj, String url) {
        return db.sql("INSERT INTO index_page (account_id, project_id, url, kind) VALUES (:a, :p, :u, 'own') RETURNING id")
                .param("a", account).param("p", proj).param("u", url).query(UUID.class).single();
    }

    private void chunk(UUID account, UUID proj, UUID page, int ord, String locale, String text, double v) {
        db.sql("""
                INSERT INTO rag_chunk (account_id, project_id, page_id, locale, ord, heading, text, embedding, embedding_model)
                VALUES (:a, :p, :pg, :l, :o, 'Kurse', :t, CAST(:v AS vector), 'test')
                """).param("a", account).param("p", proj).param("pg", page).param("l", locale).param("o", ord)
                .param("t", text).param("v", vector(v)).update();
    }

    private UUID recommendation() {
        UUID scan = scan("completed", true);
        return db.sql("""
                INSERT INTO recommendation (account_id, project_id, key, type, target, measurement_locale, priority,
                    priority_label, impact, effort, confidence, points_low, points_high, affected, text,
                    first_scan_id, last_scan_id)
                VALUES (:a, :p, 'create_faq:de:topic=how_to', 'create_faq', '{"topic":"how_to"}', 'de', 5, 'p1', 'high',
                    'medium', 'medium', 1.5, 4.5, '{}'::jsonb, '{}'::jsonb, :s, :s)
                RETURNING id
                """).param("a", s.accountId()).param("p", project).param("s", scan).query(UUID.class).single();
    }

    private void artifact(UUID rec, String status, int version) {
        db.sql("""
                INSERT INTO artifact (account_id, project_id, recommendation_id, type, locale, version, status, content)
                VALUES (:a, :p, :r, 'faq', 'de', :v, :st, CASE WHEN :st = 'ready' THEN '{"items":[]}'::jsonb END)
                """).param("a", s.accountId()).param("p", project).param("r", rec).param("v", version)
                .param("st", status).update();
    }

    @Test
    void fullTextUsesThePageLanguageAndVectorsAreSearchable() {
        UUID pg = page(s.accountId(), project, "https://ride-flumserberg.ch/kurse");
        chunk(s.accountId(), project, pg, 0, "de", "Snowboardkurse für Kinder am Flumserberg", 0.1);
        chunk(s.accountId(), project, pg, 1, "de", "Preise und Öffnungszeiten der Skischule", 0.9);

        // The german config stems "Kindern" and "Kinder" to the same lexeme; english would not.
        long german = db.sql("SELECT count(*) FROM rag_chunk WHERE project_id = :p AND tsv @@ to_tsquery('german', 'Kindern')")
                .param("p", project).query(Long.class).single();
        assertEquals(1, german);

        UUID nearest = db.sql("""
                SELECT id FROM rag_chunk WHERE account_id = :a AND project_id = :p AND locale = 'de'
                ORDER BY embedding <=> CAST(:q AS vector) LIMIT 1
                """).param("a", s.accountId()).param("p", project).param("q", vector(0.9)).query(UUID.class).single();
        String text = db.sql("SELECT text FROM rag_chunk WHERE id = :id").param("id", nearest).query(String.class).single();
        assertTrue(text.startsWith("Preise"));

        List<String> indexes = db.sql("SELECT indexname FROM pg_indexes WHERE tablename = 'rag_chunk'")
                .query(String.class).list();
        assertTrue(indexes.containsAll(List.of("idx_rag_chunk_embedding", "idx_rag_chunk_tsv", "idx_rag_chunk_scope")));
    }

    @Test
    void oneUrlPerProjectAndChunksStayInTheirAccount() throws Exception {
        page(s.accountId(), project, "https://ride-flumserberg.ch/");
        assertThrows(DataIntegrityViolationException.class, () -> page(s.accountId(), project, "https://ride-flumserberg.ch/"));

        var other = signIn();
        UUID otherProject = idOf(createProject(other, "{\"domain\":\"example.ch\",\"languages\":[\"de\"],\"country\":\"CH\"}")
                .andExpect(status().isCreated()));
        UUID otherPage = page(other.accountId(), otherProject, "https://example.ch/");
        assertThrows(DataIntegrityViolationException.class,
                () -> chunk(s.accountId(), project, otherPage, 0, "de", "fremd", 0.5));
    }

    @Test
    void oneGeneratingArtifactPerRecommendationAndTypeAndOnlyReadyRowsCount() {
        UUID rec = recommendation();
        artifact(rec, "generating", 1);
        assertThrows(DataIntegrityViolationException.class, () -> artifact(rec, "generating", 2));

        db.sql("UPDATE artifact SET status = 'ready', content = '{\"items\":[]}'::jsonb, counted = true WHERE recommendation_id = :r")
                .param("r", rec).update();
        artifact(rec, "generating", 2);

        assertThrows(DataIntegrityViolationException.class, () -> db.sql(
                "UPDATE artifact SET counted = true WHERE recommendation_id = :r AND version = 2").param("r", rec).update());
        assertThrows(DataIntegrityViolationException.class, () -> db.sql(
                "UPDATE artifact SET status = 'ready' WHERE recommendation_id = :r AND version = 2").param("r", rec).update());
    }
}
