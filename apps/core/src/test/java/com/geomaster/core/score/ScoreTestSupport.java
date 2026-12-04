package com.geomaster.core.score;

import com.geomaster.core.ApiTestSupport;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;

import java.util.UUID;

import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Seeds analysed scans, answers, extractions, mentions and citations for the GEO Score tests. */
public abstract class ScoreTestSupport extends ApiTestSupport {

    static final String VERSIONS = """
            {"engines": {"openai": {"model": "gpt-x", "priceVersion": "t"}, "gemini": {"model": "gem-x", "priceVersion": "t"}},
             "extractor": {"version": "ext-2", "fingerprint": "f"}, "resolver": "res-2"}""";

    @Autowired
    WindowLoader windows;

    @Autowired
    AnswerFactRepository facts;

    protected Session s;
    protected UUID project;
    protected UUID own;
    protected UUID prompt;
    int minute;

    @BeforeEach
    void setUp() throws Exception {
        s = signIn();
        project = idOf(createProject(s, "{\"domain\":\"ride-flumserberg.ch\",\"languages\":[\"de\"],\"country\":\"CH\"}")
                .andExpect(status().isCreated()));
        own = db.sql("SELECT id FROM brand WHERE project_id = :p AND kind = 'own'").param("p", project).query(UUID.class).single();
        prompt = db.sql("INSERT INTO prompt (account_id, project_id, locale, topic) VALUES (:a, :p, 'de', 'pricing') RETURNING id")
                .param("a", s.accountId()).param("p", project).query(UUID.class).single();
        db.sql("INSERT INTO prompt_version (prompt_id, version, account_id, text) VALUES (:pr, 1, :a, 'Preise?')")
                .param("pr", prompt).param("a", s.accountId()).update();
    }

    /** A finished scan, {@code minute} minutes after an anchor so the order is fixed. */
    protected UUID scan(String status, boolean analysed) {
        minute++;
        return db.sql("""
                INSERT INTO scan (account_id, project_id, status, trigger, samples, versions, finished_at, analysed_at)
                VALUES (:a, :p, :st, 'schedule', 1, CAST(:v AS jsonb),
                        timestamptz '2026-12-01 08:00Z' + make_interval(mins => :m),
                        CASE WHEN :an THEN now() END) RETURNING id
                """).param("a", s.accountId()).param("p", project).param("st", status).param("v", VERSIONS)
                .param("m", minute).param("an", analysed).query(UUID.class).single();
    }

    protected record Unit(UUID id, UUID extraction) {}

    /** A done unit with its answer and, unless {@code extraction} is null, an extraction in that state and version. */
    protected Unit unit(UUID scan, String engine, int sample, String extractionStatus, String extractorVersion) {
        UUID call = db.sql("""
                INSERT INTO llm_call (cache_key, engine, model, model_version, locale, prompt_sha256, answer_text, cost_chf, price_version, latency_ms)
                VALUES (:k, :e, 'm', 'm-2026', 'de', repeat('a', 64), 'answer', 0.01, 't', 5) RETURNING id
                """).param("k", UUID.randomUUID().toString()).param("e", engine).query(UUID.class).single();
        UUID unit = db.sql("""
                INSERT INTO scan_unit (account_id, scan_id, prompt_id, prompt_version, engine, locale, sample, status, llm_call_id)
                VALUES (:a, :s, :p, 1, :e, 'de', :n, 'done', :c) RETURNING id
                """).param("a", s.accountId()).param("s", scan).param("p", prompt).param("e", engine).param("n", sample)
                .param("c", call).query(UUID.class).single();
        UUID ext = extractionStatus == null ? null : db.sql("""
                INSERT INTO answer_extraction (llm_call_id, extractor_version, status, status_reason, model, price_version, finished_at)
                VALUES (:c, :v, :st, CASE WHEN :st = 'failed' THEN 'refused' END, 'h', 't', now()) RETURNING id
                """).param("c", call).param("v", extractorVersion).param("st", extractionStatus).query(UUID.class).single();
        return new Unit(unit, ext);
    }

    protected void mention(UUID scan, Unit u, int ordinal, UUID brand, int position) {
        mention(scan, u, ordinal, brand, position, "neutral");
    }

    protected void mention(UUID scan, Unit u, int ordinal, UUID brand, int position, String sentiment) {
        db.sql("""
                INSERT INTO answer_brand (extraction_id, ordinal, name, normalized, sentiment, recommended, evidence, position)
                VALUES (:e, :o, 'n', 'n', 'neutral', false, 'n', :pos)
                """).param("e", u.extraction()).param("o", ordinal).param("pos", position).update();
        db.sql("""
                INSERT INTO scan_mention (account_id, scan_id, scan_unit_id, extraction_id, ordinal, brand_id, extracted_name,
                                          position, sentiment, recommended, resolver_version)
                VALUES (:a, :s, :u, :e, :o, :b, 'n', :pos, :sent, false, 'res-2')
                """).param("a", s.accountId()).param("s", scan).param("u", u.id()).param("e", u.extraction())
                .param("o", ordinal).param("b", brand).param("pos", position).param("sent", sentiment).update();
    }

    protected void citation(UUID scan, Unit u, String url, String cls, UUID brand) {
        citation(scan, u, url, "d.ch", cls, brand);
    }

    protected void citation(UUID scan, Unit u, String url, String domain, String cls, UUID brand) {
        db.sql("""
                INSERT INTO scan_citation (account_id, scan_id, scan_unit_id, url, domain, source, class, brand_id, resolver_version)
                VALUES (:a, :s, :u, :url, :d, 'provider', :c, :b, 'res-2')
                """).param("a", s.accountId()).param("s", scan).param("u", u.id()).param("url", url).param("d", domain)
                .param("c", cls).param("b", brand).update();
    }

    protected UUID competitor(String name, boolean deleted) {
        return db.sql("""
                INSERT INTO brand (account_id, project_id, kind, name, deleted_at)
                VALUES (:a, :p, 'competitor', :n, CASE WHEN :d THEN now() END) RETURNING id
                """).param("a", s.accountId()).param("p", project).param("n", name).param("d", deleted)
                .query(UUID.class).single();
    }
}
