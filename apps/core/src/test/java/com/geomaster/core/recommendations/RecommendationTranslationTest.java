package com.geomaster.core.recommendations;

import com.geomaster.core.providers.AnswerRequest;
import com.geomaster.core.providers.CostCalculator;
import com.geomaster.core.providers.Engine;
import com.geomaster.core.providers.ProviderAdapter;
import com.geomaster.core.providers.ProviderAnswer;
import com.geomaster.core.providers.StructuredRequest;
import com.geomaster.core.providers.StructuredResult;
import com.geomaster.core.score.ScoreTestSupport;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.TestPropertySource;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Lazy per-locale translation, cached in the row, with its cost record (recommendations T9; REQ-9, REQ-10). */
@Import(RecommendationTranslationTest.Fakes.class)
@TestPropertySource(properties = "geomaster.recommendations.translator.async=false")
class RecommendationTranslationTest extends ScoreTestSupport {

    static final JsonMapper JSON = JsonMapper.builder().build();
    static final List<StructuredRequest> REQUESTS = new ArrayList<>();
    static volatile Function<StructuredRequest, StructuredResult> behaviour = RecommendationTranslationTest::scripted;

    /** "Translates" by prefixing the target language to each field. */
    static StructuredResult scripted(StructuredRequest r) {
        JsonNode doc = JSON.readTree(r.document());
        String to = r.instruction().contains("(en)") ? "EN" : r.instruction().contains("(fr)") ? "FR" : "XX";
        List<String> assumptions = new ArrayList<>();
        doc.get("assumptions").forEach(a -> assumptions.add(to + " " + a.asString()));
        String json = JSON.writeValueAsString(Map.of("title", to + " " + doc.get("title").asString(),
                "whyItMatters", to + " " + doc.get("whyItMatters").asString(),
                "startHere", to + " " + doc.get("startHere").asString(), "assumptions", assumptions));
        return new StructuredResult(json, StructuredResult.END_TURN, r.model(), r.model() + "-20261201", 400, 200,
                Duration.ofMillis(300));
    }

    @TestConfiguration
    static class Fakes {
        @Bean
        RecommendationTranslator testTranslator(RecommendationTranslatorProperties props, CostCalculator costs) {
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
            return new RecommendationTranslator(claude, props, costs);
        }
    }

    UUID scan;

    @BeforeEach
    void reset() {
        REQUESTS.clear();
        behaviour = RecommendationTranslationTest::scripted;
        scan = scan("completed", true);
        db.sql("INSERT INTO recommendation_run (account_id, project_id, scan_id, status) VALUES (:a, :p, :s, 'done')")
                .param("a", s.accountId()).param("p", project).param("s", scan).update();
    }

    String url() {
        return "/v1/projects/" + project + "/recommendations";
    }

    /** A recommendation with model text in German, or template text when {@code title} is null. */
    UUID rec(String key, String title) {
        String text = title == null ? "{\"source\":\"template\",\"locales\":{}}"
                : "{\"source\":\"model\",\"locales\":{\"de\":{\"title\":\"" + title
                + "\",\"whyItMatters\":\"Weil.\",\"startHere\":\"Heute.\",\"assumptions\":[\"A1\"]}}}";
        String affected = "{\"answers\":12,\"ownNamed\":2,\"windowAnswers\":40,\"cells\":[{\"promptId\":\"" + prompt
                + "\",\"engine\":\"gemini\",\"locale\":\"de\",\"answers\":12,\"ownNamed\":2}]}";
        return db.sql("""
                INSERT INTO recommendation (account_id, project_id, key, type, target, measurement_locale, priority,
                    priority_label, impact, effort, confidence, points_low, points_high, affected, text,
                    first_scan_id, last_scan_id)
                VALUES (:a, :p, :k, 'create_faq', '{"topic":"how_to"}', 'de', 5, 'p1', 'high', 'medium', 'medium',
                    1.5, 4.5, CAST(:af AS jsonb), CAST(:tx AS jsonb), :s, :s)
                RETURNING id
                """).param("a", s.accountId()).param("p", project).param("k", key).param("af", affected)
                .param("tx", text).param("s", scan).query(UUID.class).single();
    }

    String cached(UUID id, String locale) {
        return db.sql("SELECT text -> 'locales' -> CAST(:l AS text) ->> 'title' FROM recommendation WHERE id = :id")
                .param("l", locale).param("id", id).query(String.class).optional().orElse(null);
    }

    List<String> translateCalls() {
        return db.sql("SELECT outcome FROM recommendation_llm_call WHERE project_id = :p AND purpose = 'translate' ORDER BY created_at")
                .param("p", project).query(String.class).list();
    }

    @Test
    void readingInAnotherLanguageServesTheStoredOneAndCachesATranslation() throws Exception {
        UUID id = rec("create_faq:de:topic=how_to", "Fragen beantworten");

        // First read: the German text, while the English one is made (synchronously here).
        mvc.perform(get(url()).header("Authorization", s.token()).header("Accept-Language", "en"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[0].textLocale").value("de"))
                .andExpect(jsonPath("$.items[0].title").value("Fragen beantworten"));
        assertEquals("EN Fragen beantworten", cached(id, "en"));
        assertEquals(List.of("ok"), translateCalls());
        assertTrue(REQUESTS.getFirst().instruction().contains("German (de) into English (en)"));
        assertEquals("claude-haiku-5-5", REQUESTS.getFirst().model());

        // Next reads are served from the cache, without another call.
        mvc.perform(get(url() + "/" + id).header("Authorization", s.token()).header("Accept-Language", "en"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.summary.textLocale").value("en"))
                .andExpect(jsonPath("$.summary.title").value("EN Fragen beantworten"))
                .andExpect(jsonPath("$.whyItMatters").value("EN Weil."))
                .andExpect(jsonPath("$.assumptions[0]").value("EN A1"));
        mvc.perform(get(url()).header("Authorization", s.token()).header("Accept-Language", "de"))
                .andExpect(jsonPath("$.items[0].textLocale").value("de"));
        assertEquals(1, REQUESTS.size());
        assertEquals(1, translateCalls().size());
    }

    @Test
    void templateTextIsNeverTranslated() throws Exception {
        rec("create_faq:de:topic=how_to", null);
        mvc.perform(get(url()).header("Authorization", s.token()).header("Accept-Language", "fr"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[0].textSource").value("template"));
        assertEquals(0, REQUESTS.size());
    }

    @Test
    void aRefusedTranslationIsRecordedAndTheStoredLanguageKeepsBeingServed() throws Exception {
        behaviour = r -> new StructuredResult("", StructuredResult.REFUSAL, r.model(), r.model(), 300, 0,
                Duration.ofMillis(100));
        UUID id = rec("create_faq:de:topic=how_to", "Fragen beantworten");
        mvc.perform(get(url() + "/" + id).header("Authorization", s.token()).header("Accept-Language", "fr"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.summary.textLocale").value("de"));
        assertEquals(null, cached(id, "fr"));
        assertEquals(List.of("refusal"), translateCalls());
    }

    @Test
    void invalidOutputIsRejected() {
        String bad = "{\"title\":\"\",\"whyItMatters\":\"x\",\"startHere\":\"y\",\"assumptions\":[]}";
        JsonNode source = JSON.readTree("{\"title\":\"t\",\"whyItMatters\":\"w\",\"startHere\":\"s\",\"assumptions\":[\"a\"]}");
        assertEquals(null, RecommendationTranslator.parse(bad, source));
        assertEquals(null, RecommendationTranslator.parse("not json", source));
        String extra = "{\"title\":\"T\",\"whyItMatters\":\"W\",\"startHere\":\"S\",\"assumptions\":[\"a\",\"b\"]}";
        assertEquals(1, RecommendationTranslator.parse(extra, source).get("assumptions").size());
    }
}
