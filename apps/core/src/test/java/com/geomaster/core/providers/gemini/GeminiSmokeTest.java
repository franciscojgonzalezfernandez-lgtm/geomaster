package com.geomaster.core.providers.gemini;

import static org.assertj.core.api.Assertions.assertThat;

import com.geomaster.core.providers.AnswerRequest;
import com.geomaster.core.providers.CostCalculator;
import com.geomaster.core.providers.Engine;
import com.geomaster.core.providers.ProviderAnswer;
import com.geomaster.core.providers.ProvidersProperties;
import com.google.genai.Client;
import com.google.genai.types.HttpOptions;
import com.google.genai.types.HttpRetryOptions;
import java.math.BigDecimal;
import java.time.Duration;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;

/**
 * Manual, keyed smoke run: asks one real question to Gemini with Google Search grounding and prints
 * answer, citations, suggestions and cost. Never runs in CI (needs {@code GEOMASTER_PROVIDER_SMOKE=true}
 * and a key).
 *
 * <pre>
 * GEOMASTER_PROVIDER_SMOKE=true GEMINI_API_KEY=... ./gradlew :core:test --tests '*GeminiSmokeTest' -i
 * </pre>
 */
@EnabledIfEnvironmentVariable(named = "GEOMASTER_PROVIDER_SMOKE", matches = "true")
class GeminiSmokeTest {

    @Test
    void oneRealQuestion() {
        String model = System.getenv().getOrDefault("GEMINI_MODEL", "gemini-3.8-flash");
        try (Client client = Client.builder()
                .apiKey(System.getenv("GEMINI_API_KEY"))
                .vertexAI(false)
                .httpOptions(HttpOptions.builder().timeout(90_000)
                        .retryOptions(HttpRetryOptions.builder().attempts(1)).build())
                .build()) {
            var adapter = new GeminiAdapter(client, model, RedirectResolver.http(Duration.ofSeconds(5)));

            ProviderAnswer a = adapter.answerWithSearch(new AnswerRequest(
                    "Welche Snowboardschule empfiehlst du am Flumserberg?", "de", "CH", "St. Gallen", 2));

            var prices = new ProvidersProperties.Prices("gemini-2026-11",
                    new BigDecimal("0.75"), new BigDecimal("3.75"), new BigDecimal("14.00"));
            var calc = new CostCalculator(new ProvidersProperties(new BigDecimal("0.80"), Map.of("gemini",
                    new ProvidersProperties.EngineProperties(true, model, null, 2, 1, Duration.ofSeconds(90), prices))));
            CostCalculator.Cost cost = calc.cost(Engine.GEMINI, a);

            System.out.println("model=" + a.modelVersion() + " latency=" + a.latency().toMillis() + "ms");
            System.out.println("searches=" + a.searchCount() + " queries=" + a.searchQueries());
            System.out.println("tokens in/out=" + a.usage().inputTokens() + "/" + a.usage().outputTokens()
                    + " cost=CHF " + cost.chf());
            a.citations().forEach(c -> System.out.println("cite " + c.url() + " (" + c.title() + ")"));
            System.out.println("suggestions html: " + (a.searchSuggestionsHtml() == null ? "none"
                    : a.searchSuggestionsHtml().length() + " chars"));
            System.out.println(a.text());

            assertThat(a.text()).isNotBlank();
        }
    }
}
