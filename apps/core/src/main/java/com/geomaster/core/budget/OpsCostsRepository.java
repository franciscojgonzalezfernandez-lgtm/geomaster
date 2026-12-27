package com.geomaster.core.budget;

import org.springframework.jdbc.core.simple.JdbcClient;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;

/**
 * Cross-account cost reads for the operator backoffice (budget-guard-backoffice REQ-11). These queries
 * span every account on purpose: they are reachable only with the {@code ops} token scope.
 *
 * <p>Purposes and their tables: {@code scan_answers} ({@code llm_call}, shared across accounts),
 * {@code extraction} ({@code answer_extraction}), {@code onboarding}, {@code recommendations},
 * {@code embeddings}, {@code artifacts}, {@code free_tool} (question and extraction of an anonymous check, always
 * Claude; its answer is in {@code scan_answers}). Rows count in the month they were created (provider calls) or
 * finished (extraction, artifacts), as for the guard.
 */
public final class OpsCostsRepository {

    /** Provider of a model name, for tables that record the model but not the provider. */
    private static final String PROVIDER = """
            CASE WHEN m LIKE 'claude%' THEN 'claude'
                 WHEN m LIKE 'gemini%' OR m LIKE 'text-embedding-0%' THEN 'gemini'
                 WHEN m LIKE 'gpt%' OR m ~ '^o[0-9]' OR m LIKE 'text-embedding%' THEN 'openai'
                 ELSE 'other' END""";

    private static final String CALLS = """
            SELECT 'scan_answers' AS purpose, engine AS provider, cost_chf AS cost FROM llm_call
             WHERE created_at >= :from AND created_at < :to
            UNION ALL
            SELECT 'extraction', %1$s, cost_chf FROM (SELECT model AS m, cost_chf FROM answer_extraction
             WHERE finished_at >= :from AND finished_at < :to) x
            UNION ALL
            SELECT 'onboarding', %1$s, cost_chf FROM (SELECT COALESCE(model, requested_model) AS m, cost_chf FROM onboarding_llm_call
             WHERE created_at >= :from AND created_at < :to) x
            UNION ALL
            SELECT 'recommendations', %1$s, cost_chf FROM (SELECT COALESCE(model, requested_model) AS m, cost_chf FROM recommendation_llm_call
             WHERE created_at >= :from AND created_at < :to) x
            UNION ALL
            SELECT 'embeddings', %1$s, cost_chf FROM (SELECT model AS m, cost_chf FROM rag_embedding_call
             WHERE created_at >= :from AND created_at < :to) x
            UNION ALL
            SELECT 'artifacts', %1$s, cost_chf FROM (SELECT model AS m, cost_chf FROM artifact
             WHERE finished_at >= :from AND finished_at < :to) x
            UNION ALL
            SELECT 'free_tool', 'claude', cost_chf FROM free_check
             WHERE created_at >= :from AND created_at < :to AND cost_chf > 0
            """.formatted(PROVIDER);

    /** Per account and project: attributed scan cost (0 on a cache hit) plus the account-owned calls. */
    private static final String ATTRIBUTED = """
            SELECT u.account_id, s.project_id, u.cost_chf AS cost, 1 AS answer
              FROM scan_unit u JOIN scan s ON s.id = u.scan_id AND s.account_id = u.account_id
             WHERE u.status = 'done' AND u.finished_at >= :from AND u.finished_at < :to
            UNION ALL
            SELECT account_id, project_id, cost_chf, 0 FROM onboarding_llm_call WHERE created_at >= :from AND created_at < :to
            UNION ALL
            SELECT account_id, project_id, cost_chf, 0 FROM recommendation_llm_call WHERE created_at >= :from AND created_at < :to
            UNION ALL
            SELECT account_id, project_id, cost_chf, 0 FROM rag_embedding_call WHERE created_at >= :from AND created_at < :to
            UNION ALL
            SELECT account_id, project_id, cost_chf, 0 FROM artifact WHERE finished_at >= :from AND finished_at < :to
            """;

    private final JdbcClient db;

    public OpsCostsRepository(JdbcClient db) {
        this.db = db;
    }

    public List<OpsCosts.Line> byPurpose(Instant from, Instant to) {
        return lines("purpose", from, to);
    }

    public List<OpsCosts.Line> byProvider(Instant from, Instant to) {
        return lines("provider", from, to);
    }

    private List<OpsCosts.Line> lines(String column, Instant from, Instant to) {
        return db.sql("SELECT " + column + " AS key, count(*) AS calls, COALESCE(sum(cost), 0) AS cost FROM (" + CALLS
                        + ") c GROUP BY 1 ORDER BY 3 DESC, 1")
                .param("from", utc(from)).param("to", utc(to))
                .query((rs, i) -> new OpsCosts.Line(rs.getString("key"), rs.getLong("calls"), rs.getBigDecimal("cost")))
                .list();
    }

    public List<OpsCosts.AccountCost> topAccounts(Instant from, Instant to, int limit) {
        return db.sql("""
                        SELECT a.id, a.name, a.plan_id, sum(c.cost) AS cost, sum(c.answer) AS answers
                          FROM (%s) c JOIN account a ON a.id = c.account_id
                         GROUP BY a.id, a.name, a.plan_id
                         ORDER BY cost DESC, a.id LIMIT :limit
                        """.formatted(ATTRIBUTED))
                .param("from", utc(from)).param("to", utc(to)).param("limit", limit)
                .query((rs, i) -> new OpsCosts.AccountCost(rs.getObject("id", java.util.UUID.class), rs.getString("name"),
                        rs.getString("plan_id"), rs.getBigDecimal("cost"), rs.getLong("answers"),
                        perAnswer(rs.getBigDecimal("cost"), rs.getLong("answers"))))
                .list();
    }

    public List<OpsCosts.ProjectCost> topProjects(Instant from, Instant to, int limit) {
        return db.sql("""
                        SELECT p.id, p.account_id, p.domain, sum(c.cost) AS cost, sum(c.answer) AS answers
                          FROM (%s) c JOIN project p ON p.id = c.project_id AND p.account_id = c.account_id
                         GROUP BY p.id, p.account_id, p.domain
                         ORDER BY cost DESC, p.id LIMIT :limit
                        """.formatted(ATTRIBUTED))
                .param("from", utc(from)).param("to", utc(to)).param("limit", limit)
                .query((rs, i) -> new OpsCosts.ProjectCost(rs.getObject("id", java.util.UUID.class),
                        rs.getObject("account_id", java.util.UUID.class), rs.getString("domain"), rs.getBigDecimal("cost"),
                        rs.getLong("answers"), perAnswer(rs.getBigDecimal("cost"), rs.getLong("answers"))))
                .list();
    }

    /** Cost per answer in CHF, 4 decimals; null without answers. */
    static BigDecimal perAnswer(BigDecimal cost, long answers) {
        return answers == 0 ? null : cost.divide(BigDecimal.valueOf(answers), 4, RoundingMode.HALF_UP);
    }

    private static OffsetDateTime utc(Instant instant) {
        return OffsetDateTime.ofInstant(instant, ZoneOffset.UTC);
    }
}
