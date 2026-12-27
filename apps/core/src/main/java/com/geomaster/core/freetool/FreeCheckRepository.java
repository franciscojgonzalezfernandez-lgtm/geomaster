package com.geomaster.core.freetool;

import org.springframework.jdbc.core.simple.JdbcClient;
import tools.jackson.databind.json.JsonMapper;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Rows of the free tool (free-tool design). They belong to no account, so no query here is tenant-scoped. */
public final class FreeCheckRepository {

    /** "geo-free" as a number: only this feature takes this advisory lock. */
    private static final long LOCK_KEY = 0x67656f2d66726565L;
    private static final String OPEN = " AND status IN ('queued', 'running')";
    private static final JsonMapper JSON = JsonMapper.builder().build();

    /** How many checks started since a moment: by this client, for this domain, and by everyone. */
    public record Usage(int client, int domain, int all) {}

    private final JdbcClient db;

    public FreeCheckRepository(JdbcClient db) {
        this.db = db;
    }

    /** Serialises starts until the transaction ends, so parallel requests cannot pass a limit together. */
    void lock() {
        db.sql("SELECT pg_advisory_xact_lock(:k)").param("k", LOCK_KEY).query((rs, i) -> 1).single();
    }

    /** The newest check of the same question setting since {@code since} that finished, or is open and not timed out (REQ-9). */
    Optional<UUID> findReusable(FreeChecks.Request r, Instant since, Instant openSince) {
        return db.sql("""
                SELECT id FROM free_check
                WHERE domain = :d AND engine = :e AND locale = :l AND country = :c AND created_at > :since
                  AND (status = 'done' OR (status IN ('queued', 'running') AND created_at > :open))
                ORDER BY created_at DESC
                LIMIT 1
                """)
                .param("d", r.domain()).param("e", r.engine().id()).param("l", r.locale()).param("c", r.country())
                .param("since", at(since)).param("open", at(openSince))
                .query(UUID.class).optional();
    }

    Usage usage(String clientKey, String domain, Instant since) {
        return db.sql("""
                SELECT count(*) FILTER (WHERE client_key = :k) AS client,
                       count(*) FILTER (WHERE domain = :d) AS domain,
                       count(*) AS total
                FROM free_check WHERE created_at > :since
                """)
                .param("k", clientKey).param("d", domain).param("since", at(since))
                .query((rs, i) -> new Usage(rs.getInt("client"), rs.getInt("domain"), rs.getInt("total"))).single();
    }

    UUID insert(FreeChecks.Request r, Instant now) {
        return db.sql("""
                INSERT INTO free_check (domain, engine, locale, country, client_key, created_at)
                VALUES (:d, :e, :l, :c, :k, :now) RETURNING id
                """)
                .param("d", r.domain()).param("e", r.engine().id()).param("l", r.locale()).param("c", r.country())
                .param("k", r.clientKey()).param("now", at(now))
                .query(UUID.class).single();
    }

    // The writes below return false (or do nothing) once the check has ended, so a late step cannot reopen it.

    boolean markRunning(UUID id) {
        return db.sql("UPDATE free_check SET status = 'running' WHERE id = :id AND status = 'queued'").param("id", id).update() == 1;
    }

    boolean saveQuestion(UUID id, FreeQuestionWriter.Question q) {
        return db.sql("UPDATE free_check SET brand = :b, category = :c, question = :q WHERE id = :id" + OPEN)
                .param("b", q.brand()).param("c", q.category()).param("q", q.text()).param("id", id).update() == 1;
    }

    boolean saveAnswer(UUID id, UUID llmCallId) {
        return db.sql("UPDATE free_check SET llm_call_id = :c WHERE id = :id" + OPEN)
                .param("c", llmCallId).param("id", id).update() == 1;
    }

    void finish(UUID id, FreeCheckResult result, Instant now) {
        db.sql("UPDATE free_check SET status = 'done', result = CAST(:r AS jsonb), finished_at = :t WHERE id = :id" + OPEN)
                .param("r", JSON.writeValueAsString(result)).param("t", at(now)).param("id", id).update();
    }

    void fail(UUID id, String reason, Instant now) {
        db.sql("UPDATE free_check SET status = 'failed', fail_reason = :r, finished_at = :t WHERE id = :id" + OPEN)
                .param("r", reason).param("t", at(now)).param("id", id).update();
    }

    /** Also after the check has ended: the call was billed (REQ-12). */
    void addCost(UUID id, BigDecimal chf) {
        db.sql("UPDATE free_check SET cost_chf = cost_chf + :c WHERE id = :id").param("c", chf).param("id", id).update();
    }

    String answerText(UUID llmCallId) {
        return db.sql("SELECT answer_text FROM llm_call WHERE id = :id").param("id", llmCallId).query(String.class).single();
    }

    /** A check with its answer; one still open and started before {@code openSince} reads as timed out (REQ-8). */
    Optional<FreeCheckView> find(UUID id, Instant openSince) {
        return db.sql("""
                SELECT f.*, c.answer_text, c.search_suggestions_html
                FROM free_check f LEFT JOIN llm_call c ON c.id = f.llm_call_id AND f.status = 'done'
                WHERE f.id = :id
                """).param("id", id)
                .query((rs, i) -> {
                    Instant created = rs.getObject("created_at", OffsetDateTime.class).toInstant();
                    String status = rs.getString("status");
                    boolean stuck = !status.equals("done") && !status.equals("failed") && !created.isAfter(openSince);
                    String text = rs.getString("answer_text");
                    String result = rs.getString("result");
                    List<FreeCheckView.Brand> brands = result == null ? List.of()
                            : JSON.readValue(result, FreeCheckResult.class).brands().stream()
                                    .map(b -> new FreeCheckView.Brand(b.name(), b.position(), b.own())).toList();
                    return new FreeCheckView(id, rs.getString("domain"), rs.getString("engine"), rs.getString("locale"),
                            rs.getString("country"), stuck ? "failed" : status,
                            stuck ? FreeCheckRunner.TIMEOUT : rs.getString("fail_reason"),
                            rs.getString("brand"), rs.getString("category"), rs.getString("question"),
                            text == null ? null : new FreeCheckView.Answer(text,
                                    citations(rs.getObject("llm_call_id", UUID.class)), rs.getString("search_suggestions_html")),
                            brands, created);
                }).optional();
    }

    private List<FreeCheckView.Citation> citations(UUID llmCallId) {
        return db.sql("SELECT url, title, domain FROM llm_call_citation WHERE llm_call_id = :c ORDER BY position")
                .param("c", llmCallId)
                .query((rs, i) -> new FreeCheckView.Citation(rs.getString("url"), rs.getString("title"), rs.getString("domain")))
                .list();
    }

    /** Forgets client keys and deletes checks past their retention (REQ-16). */
    void clean(Instant now, Duration keepClientKey, Duration keepCheck) {
        db.sql("DELETE FROM free_check WHERE created_at < :t").param("t", at(now.minus(keepCheck))).update();
        db.sql("UPDATE free_check SET client_key = NULL WHERE client_key IS NOT NULL AND created_at < :t")
                .param("t", at(now.minus(keepClientKey))).update();
    }

    private static OffsetDateTime at(Instant i) {
        return OffsetDateTime.ofInstant(i, ZoneOffset.UTC);
    }
}
