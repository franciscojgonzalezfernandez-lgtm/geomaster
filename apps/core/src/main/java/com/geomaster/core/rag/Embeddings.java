package com.geomaster.core.rag;

import com.geomaster.core.providers.CostCalculator;
import com.geomaster.core.providers.EmbeddingProvider;
import com.geomaster.core.providers.ProviderException;
import org.springframework.jdbc.core.simple.JdbcClient;

import java.util.List;
import java.util.UUID;

/**
 * Embeds texts for one project and records the call in {@code rag_embedding_call} with model, tokens,
 * cost and latency (artifacts REQ-4, REQ-6, NFR-04). A failed call is recorded with outcome
 * {@code error} and rethrown, so the queue decides on retries.
 */
public class Embeddings {

    private final EmbeddingProvider provider;
    private final RagProperties props;
    private final CostCalculator costs;
    private final JdbcClient db;

    public Embeddings(EmbeddingProvider provider, RagProperties props, CostCalculator costs, JdbcClient db) {
        this.provider = provider;
        this.props = props;
        this.costs = costs;
        this.db = db;
    }

    /**
     * @param pageId the indexed page for {@code INDEX} calls, null for queries
     * @return vectors in input order
     */
    public EmbeddingProvider.EmbeddingResult embed(UUID accountId, UUID projectId, UUID pageId, List<String> texts,
                                                   EmbeddingProvider.Purpose purpose) {
        if (texts.isEmpty()) {
            return new EmbeddingProvider.EmbeddingResult(List.of(), provider.model(), 0, java.time.Duration.ZERO);
        }
        long started = System.nanoTime();
        try {
            EmbeddingProvider.EmbeddingResult r = provider.embed(texts, purpose);
            CostCalculator.Cost cost = costs.cost(props.embeddingPrices(), r.inputTokens(), 0);
            record(accountId, projectId, pageId, purpose, r.model(), r.inputTokens(), cost, millis(r.latency().toNanos()), "ok");
            return r;
        } catch (ProviderException e) {
            record(accountId, projectId, pageId, purpose, provider.model(), 0,
                    new CostCalculator.Cost(java.math.BigDecimal.ZERO, props.embeddingPrices().version()),
                    millis(System.nanoTime() - started), "error");
            throw e;
        }
    }

    private void record(UUID accountId, UUID projectId, UUID pageId, EmbeddingProvider.Purpose purpose, String model,
                        long tokens, CostCalculator.Cost cost, int latencyMs, String outcome) {
        db.sql("""
                INSERT INTO rag_embedding_call (account_id, project_id, page_id, purpose, model, input_tokens, cost_chf,
                                                price_version, latency_ms, outcome)
                VALUES (:account, :project, :page, :purpose, :model, :tokens, :cost, :version, :latency, :outcome)
                """)
                .param("account", accountId).param("project", projectId).param("page", pageId)
                .param("purpose", purpose.id()).param("model", model).param("tokens", Math.toIntExact(tokens))
                .param("cost", cost.chf()).param("version", cost.priceVersion()).param("latency", latencyMs)
                .param("outcome", outcome)
                .update();
    }

    private static int millis(long nanos) {
        return (int) Math.min(Integer.MAX_VALUE, Math.max(0, nanos / 1_000_000));
    }
}
