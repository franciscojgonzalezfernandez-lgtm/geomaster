package com.geomaster.core.rag;

import com.geomaster.core.providers.CostCalculator;
import com.geomaster.core.providers.EmbeddingProvider;
import com.geomaster.core.providers.ProviderException;
import com.geomaster.core.providers.ProvidersProperties;
import com.geomaster.core.score.ScoreTestSupport;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Duration;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

/** Every embedding call is recorded with model, tokens and cost, failures too (artifacts REQ-6). */
class EmbeddingsTest extends ScoreTestSupport {

    static final ProvidersProperties.Prices PRICES = new ProvidersProperties.Prices("openai-embed-test",
            new BigDecimal("0.02"), BigDecimal.ZERO, BigDecimal.ZERO);

    private Embeddings embeddings(EmbeddingProvider provider) {
        RagProperties rag = new RagProperties(true, null, null, null, null, null, null, null, null, PRICES);
        CostCalculator costs = new CostCalculator(new ProvidersProperties(new BigDecimal("0.80"), Map.of()));
        return new Embeddings(provider, rag, costs, db);
    }

    private static EmbeddingProvider fake(boolean fail) {
        return new EmbeddingProvider() {
            public String model() { return "text-embedding-3-small"; }
            public int dimensions() { return 2; }
            public EmbeddingResult embed(List<String> texts, Purpose purpose) {
                if (fail) {
                    throw new ProviderException("HTTP 503: down", true, null);
                }
                return new EmbeddingResult(texts.stream().map(t -> new float[] {1f, 0f}).toList(),
                        "text-embedding-3-small", 500_000, Duration.ofMillis(40));
            }
        };
    }

    @Test
    void recordsTokensAndCostOfASuccessfulCall() {
        var r = embeddings(fake(false)).embed(s.accountId(), project, null, List.of("a", "b"),
                EmbeddingProvider.Purpose.QUERY);
        assertEquals(2, r.vectors().size());
        var row = db.sql("SELECT purpose, model, input_tokens, cost_chf, price_version, outcome FROM rag_embedding_call "
                + "WHERE account_id = :a").param("a", s.accountId()).query().singleRow();
        assertEquals("query", row.get("purpose"));
        assertEquals(500_000, row.get("input_tokens"));
        // 0.5 M tokens × USD 0.02 × 0.80 = CHF 0.008
        assertEquals(0, new BigDecimal("0.008").compareTo((BigDecimal) row.get("cost_chf")));
        assertEquals("openai-embed-test", row.get("price_version"));
        assertEquals("ok", row.get("outcome"));
    }

    @Test
    void recordsAFailedCallAndRethrows() {
        assertThrows(ProviderException.class, () -> embeddings(fake(true)).embed(s.accountId(), project, null,
                List.of("a"), EmbeddingProvider.Purpose.INDEX));
        assertEquals("error", db.sql("SELECT outcome FROM rag_embedding_call WHERE account_id = :a")
                .param("a", s.accountId()).query(String.class).single());
    }

    @Test
    void emptyInputMakesNoCall() {
        assertEquals(0, embeddings(fake(true)).embed(s.accountId(), project, null, List.of(),
                EmbeddingProvider.Purpose.INDEX).vectors().size());
        assertEquals(0, db.sql("SELECT count(*) FROM rag_embedding_call WHERE account_id = :a")
                .param("a", s.accountId()).query(Integer.class).single());
    }
}
