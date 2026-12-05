package com.geomaster.core.recommendations;

import com.geomaster.core.providers.AnswerRequest;
import com.geomaster.core.providers.CostCalculator;
import com.geomaster.core.providers.Engine;
import com.geomaster.core.providers.ProviderAdapter;
import com.geomaster.core.providers.ProviderAnswer;
import com.geomaster.core.providers.StructuredRequest;
import com.geomaster.core.providers.StructuredResult;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.math.BigDecimal;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The agent call after generation: model text, verbatim quotes, template fallback, cost record (recommendations T4). */
@Import(RecommendationWriterJobTest.Fakes.class)
class RecommendationWriterJobTest extends RecommendationTestSupport {

    static final JsonMapper JSON = JsonMapper.builder().build();
    static final List<StructuredRequest> REQUESTS = new ArrayList<>();
    static volatile Function<StructuredRequest, StructuredResult> behaviour = RecommendationWriterJobTest::scripted;

    /** Writes every candidate; quotes 20 characters of its first excerpt, and paraphrases for c2. */
    static StructuredResult scripted(StructuredRequest r) {
        JsonNode doc = JSON.readTree(r.document());
        List<Map<String, Object>> out = new ArrayList<>();
        for (JsonNode c : doc.get("candidates")) {
            String id = c.get("id").asString();
            JsonNode ex = c.get("excerpts").get(0);
            String quote = "c2".equals(id) ? "a paraphrase that is not in the answer" : ex.get("text").asString().substring(0, 20);
            out.add(Map.of("id", id, "title", "Titel " + id, "whyItMatters", "Weil.", "startHere", "Heute.",
                    "assumptions", List.of(), "evidence", Map.of("unitId", ex.get("unitId").asString(), "quote", quote)));
        }
        return new StructuredResult(JSON.writeValueAsString(Map.of("recommendations", out)), StructuredResult.END_TURN,
                r.model(), r.model() + "-20261201", 3000, 800, Duration.ofMillis(1500));
    }

    @TestConfiguration
    static class Fakes {
        @Bean
        RecommendationWriter testWriter(RecommendationWriterProperties props, CostCalculator costs) {
            ProviderAdapter claude = new ProviderAdapter() {
                @Override
                public Engine engine() {
                    return Engine.CLAUDE;
                }

                @Override
                public ProviderAnswer answerWithSearch(AnswerRequest request) {
                    throw new UnsupportedOperationException();
                }

                @Override
                public StructuredResult extractStructured(StructuredRequest request) {
                    synchronized (REQUESTS) {
                        REQUESTS.add(request);
                    }
                    return behaviour.apply(request);
                }
            };
            return new RecommendationWriter(claude, props, costs);
        }
    }

    String textSource(String key) {
        return db.sql("SELECT text ->> 'source' FROM recommendation WHERE project_id = :p AND key = :k")
                .param("p", project).param("k", key).query(String.class).single();
    }

    @Test
    void writesModelTextAndKeepsOnlyVerbatimQuotes() {
        behaviour = RecommendationWriterJobTest::scripted;
        setUpBrands();
        UUID scan = seededScan(20, 20);
        sweep();

        Map<String, Object> faq = rec(FAQ);
        String text = faq.get("text").toString();
        assertTrue(text.contains("\"source\": \"model\"") && text.contains("\"en\"") && text.contains("Titel c"), text);
        List<Map<String, Object>> rows = db.sql("""
                SELECT key, text ->> 'source' AS source, evidence -> 0 ->> 'source' AS ev FROM recommendation
                WHERE project_id = :p ORDER BY priority DESC, key""").param("p", project).query().listOfRows();
        assertTrue(rows.stream().allMatch(r -> "model".equals(r.get("source"))), rows.toString());
        // c2's paraphrase failed the verbatim check: its evidence stays the stored excerpt.
        assertEquals("model", rows.get(0).get("ev"));
        assertEquals("excerpt", rows.get(1).get("ev"));

        Map<String, Object> call = db.sql("SELECT * FROM recommendation_llm_call WHERE project_id = :p")
                .param("p", project).query().singleRow();
        assertEquals("write", call.get("purpose"));
        assertEquals("ok", call.get("outcome"));
        assertEquals("claude-sonnet-5-5", call.get("requested_model"));
        assertEquals(3000, call.get("input_tokens"));
        assertTrue(((BigDecimal) call.get("cost_chf")).signum() > 0);
        assertEquals("done", runOf(scan).get("status"));
    }

    @Test
    void aRefusalKeepsTemplateTextAndRecordsTheFailure() {
        behaviour = r -> new StructuredResult("", StructuredResult.REFUSAL, r.model(), r.model(), 100, 0, Duration.ofMillis(5));
        try {
            setUpBrands();
            UUID scan = seededScan(20, 20);
            sweep();
            assertEquals("template", textSource(FAQ));
            assertEquals("agent_refusal", runOf(scan).get("reason"));
            assertEquals("refusal", db.sql("SELECT outcome FROM recommendation_llm_call WHERE project_id = :p")
                    .param("p", project).query(String.class).single());
        } finally {
            behaviour = RecommendationWriterJobTest::scripted;
        }
    }

    @Test
    void aProviderErrorKeepsTemplateText() {
        behaviour = r -> { throw new IllegalStateException("boom"); };
        try {
            setUpBrands();
            UUID scan = seededScan(20, 20);
            sweep();
            assertEquals("template", textSource(FAQ));
            assertEquals("done", runOf(scan).get("status"));
            assertEquals("agent_error", runOf(scan).get("reason"));
        } finally {
            behaviour = RecommendationWriterJobTest::scripted;
        }
    }
}
