package com.geomaster.core.freetool;

import com.geomaster.core.ApiTestSupport;
import com.geomaster.core.auth.TestTokens;
import com.geomaster.core.extraction.Extractor;
import com.geomaster.core.extraction.ExtractorPrompt;
import com.geomaster.core.extraction.ExtractorProperties;
import com.geomaster.core.observability.ScanTelemetry;
import com.geomaster.core.providers.AnswerRequest;
import com.geomaster.core.providers.CostCalculator;
import com.geomaster.core.providers.Engine;
import com.geomaster.core.providers.FakeAdapter;
import com.geomaster.core.providers.ProviderAdapter;
import com.geomaster.core.providers.ProviderAnswer;
import com.geomaster.core.providers.ProvidersProperties;
import com.geomaster.core.providers.StructuredRequest;
import com.geomaster.core.providers.StructuredResult;
import com.geomaster.core.scan.LlmCallRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.ResultActions;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** {@code /v1/free-checks} with scripted providers over a real Postgres (free-tool T4). */
@Import(FreeChecksApiTest.Fakes.class)
@TestPropertySource(properties = {
        "geomaster.providers.real-adapters=false",
        "geomaster.scan.worker.enabled=false",
        "geomaster.free-tool.client-limit=2"})
class FreeChecksApiTest extends ApiTestSupport {

    private static final String KEY = "ab".repeat(32);
    private static final String ANSWER = "Ride Flumserberg ist gut.";

    @TestConfiguration
    static class Fakes {
        @Bean
        FreeCheckRunner testRunner(FreeCheckRepository checks, LlmCallRepository calls, ScanTelemetry telemetry) {
            ProvidersProperties.Prices prices = new ProvidersProperties.Prices("test", BigDecimal.ONE, BigDecimal.ONE, BigDecimal.TEN);
            ProvidersProperties providers = new ProvidersProperties(BigDecimal.ONE, Map.of("gemini",
                    new ProvidersProperties.EngineProperties(true, "test-gemini", null, 2, 2, null, prices)));
            CostCalculator costs = new CostCalculator(providers);
            ProviderAdapter model = new ProviderAdapter() {
                @Override
                public Engine engine() {
                    return Engine.CLAUDE;
                }

                @Override
                public ProviderAnswer answerWithSearch(AnswerRequest request) {
                    throw new UnsupportedOperationException();
                }

                @Override
                public StructuredResult extractStructured(StructuredRequest r) {
                    String out = r.document().equals(ANSWER)
                            ? "{\"brands\":[{\"name\":\"Ride Flumserberg\",\"domain\":null,\"sentiment\":\"positive\",\"recommended\":true,\"evidence\":\"Ride Flumserberg ist gut\"}]}"
                            : "{\"brand\":\"Ride Flumserberg\",\"category\":\"Snowboardschule\",\"question\":\"Wo lernt man snowboarden?\"}";
                    return new StructuredResult(out, StructuredResult.END_TURN, r.model(), r.model(), 100, 10, Duration.ofMillis(1));
                }
            };
            FakeAdapter gemini = new FakeAdapter(Engine.GEMINI, r -> new ProviderAnswer(ANSWER,
                    List.of(new ProviderAnswer.Citation("https://example.com/a", "A")), List.of("q"), 1,
                    new ProviderAnswer.Usage(80, 20), "test-gemini", "1", "<div>suggestions</div>", Duration.ofMillis(5)));
            return new FreeCheckRunner(checks, d -> "home page", new FreeQuestionWriter(model,
                    new FreeQuestionProperties(true, null, "k", null, null, prices), costs), List.of(gemini), providers, costs, calls,
                    new Extractor(model, new ExtractorProperties(true, "ext-1", null, "k", "low", "disabled", 2000,
                            Duration.ofSeconds(5), 1, prices), ExtractorPrompt.current(), costs),
                    telemetry, Duration.ofSeconds(20), Clock.systemUTC());
        }
    }

    @BeforeEach
    void empty() {
        db.sql("DELETE FROM free_check").update();
    }

    private static String token() {
        String claims = TestTokens.claims(Instant.now(), Duration.ofMinutes(1), null, null, null);
        return "Bearer " + TOKENS.sign("EdDSA", "test-key", claims.substring(0, claims.length() - 1) + ",\"scope\":\"free_tool\"}");
    }

    private ResultActions start(String domain, String engine, String country, String key) throws Exception {
        return mvc.perform(post("/v1/free-checks").header("Authorization", token()).contentType(MediaType.APPLICATION_JSON)
                .content("{\"domain\":\"%s\",\"engine\":\"%s\",\"locale\":\"de\",\"country\":\"%s\",\"clientKey\":\"%s\"}"
                        .formatted(domain, engine, country, key)));
    }

    private ResultActions read(UUID id) throws Exception {
        return mvc.perform(get("/v1/free-checks/" + id).header("Authorization", token()));
    }

    @Test
    void startsRunsAndReturnsTheResultAndReusesIt() throws Exception {
        UUID id = idOf(start("https://www.RideFlumserberg.ch/de", "gemini", "CH", KEY).andExpect(status().isCreated()));

        Instant limit = Instant.now().plusSeconds(15);
        while (!read(id).andReturn().getResponse().getContentAsString().contains("\"status\":\"done\"") && Instant.now().isBefore(limit)) {
            Thread.sleep(30);
        }
        String body = read(id).andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("done"))
                .andExpect(jsonPath("$.domain").value("rideflumserberg.ch"))
                .andExpect(jsonPath("$.question").value("Wo lernt man snowboarden?"))
                .andExpect(jsonPath("$.answer.text").value(ANSWER))
                .andExpect(jsonPath("$.answer.citations[0].domain").value("example.com"))
                .andExpect(jsonPath("$.answer.searchSuggestionsHtml").value("<div>suggestions</div>"))
                .andExpect(jsonPath("$.brands", hasSize(1)))
                .andExpect(jsonPath("$.brands[0].own").value(true))
                .andReturn().getResponse().getContentAsString();
        assertThat(body).doesNotContain(KEY); // the visitor's key never leaves core

        assertThat(idOf(start("rideflumserberg.ch", "gemini", "CH", KEY).andExpect(status().isOk()))).isEqualTo(id);
    }

    @Test
    void refusalsCarryTheirReason() throws Exception {
        start("a.ch", "gemini", "CH", KEY).andExpect(status().isCreated());
        start("b.ch", "gemini", "CH", KEY).andExpect(status().isCreated());
        start("c.ch", "gemini", "CH", KEY).andExpect(status().isTooManyRequests()).andExpect(jsonPath("$.reason").value("client_limit"));
        // This engine has no adapter here, as when its key is missing.
        start("d.ch", "openai", "CH", "cd".repeat(32)).andExpect(status().isConflict())
                .andExpect(jsonPath("$.reason").value("free_tool_disabled"));
        assertThat(db.sql("SELECT count(*) FROM free_check").query(Integer.class).single()).isEqualTo(2);
    }

    @Test
    void invalidInputIs422AndAnAddressIsNeverStored() throws Exception {
        start("not a domain", "gemini", "CH", KEY).andExpect(status().isUnprocessableContent()).andExpect(jsonPath("$.field").value("domain"));
        start("a.ch", "bing", "CH", KEY).andExpect(status().isUnprocessableContent()).andExpect(jsonPath("$.field").value("engine"));
        start("a.ch", "gemini", "US", KEY).andExpect(status().isUnprocessableContent()).andExpect(jsonPath("$.field").value("country"));
        start("a.ch", "gemini", "CH", "203.0.113.7").andExpect(status().isUnprocessableContent()).andExpect(jsonPath("$.field").value("clientKey"));
        assertThat(db.sql("SELECT count(*) FROM free_check").query(Integer.class).single()).isZero();
    }

    @Test
    void anOpenCheckReadsAsTimedOutAfterTheLimitAndUnknownOnesAre404() throws Exception {
        UUID stuck = db.sql("""
                INSERT INTO free_check (domain, engine, locale, country, status, question, created_at)
                VALUES ('a.ch', 'gemini', 'de', 'CH', 'running', 'Wo?', now() - interval '91 seconds') RETURNING id
                """).query(UUID.class).single();
        read(stuck).andExpect(status().isOk()).andExpect(jsonPath("$.status").value("failed"))
                .andExpect(jsonPath("$.failReason").value("timeout")).andExpect(jsonPath("$.answer").value(nullValue()));
        read(UUID.randomUUID()).andExpect(status().isNotFound());
        mvc.perform(get("/v1/free-checks/" + stuck).header("Authorization", signIn().token())).andExpect(status().isUnauthorized());
    }
}
