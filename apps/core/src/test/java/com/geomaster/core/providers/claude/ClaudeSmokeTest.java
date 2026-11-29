package com.geomaster.core.providers.claude;

import static org.assertj.core.api.Assertions.assertThat;

import com.geomaster.core.providers.AnswerRequest;
import com.geomaster.core.providers.CostCalculator;
import com.geomaster.core.providers.Engine;
import com.geomaster.core.providers.ProviderAnswer;
import com.geomaster.core.providers.ProvidersProperties;
import java.math.BigDecimal;
import java.time.Duration;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;

/**
 * Manual, keyed smoke run: asks one real question to Claude with web search and prints answer,
 * citations, searches and cost. Never runs in CI (needs {@code GEOMASTER_PROVIDER_SMOKE=true} and a key).
 *
 * <pre>
 * GEOMASTER_PROVIDER_SMOKE=true ANTHROPIC_API_KEY=... ./gradlew :core:test --tests '*ClaudeSmokeTest' -i
 * </pre>
 */
@EnabledIfEnvironmentVariable(named = "GEOMASTER_PROVIDER_SMOKE", matches = "true")
class ClaudeSmokeTest {

    @Test
    void oneRealQuestion() {
        String model = System.getenv().getOrDefault("CLAUDE_MODEL", "claude-sonnet-5-5");
        var adapter = new ClaudeAdapter(AnthropicClients.create(System.getenv("ANTHROPIC_API_KEY"),
                Duration.ofSeconds(90)), model);

        ProviderAnswer a = adapter.answerWithSearch(new AnswerRequest(
                "Welche Snowboardschule empfiehlst du am Flumserberg?", "de", "CH", "St. Gallen", 2));

        var prices = new ProvidersProperties.Prices("anthropic-2026-11",
                new BigDecimal("2.00"), new BigDecimal("10.00"), new BigDecimal("10.00"));
        var calc = new CostCalculator(new ProvidersProperties(new BigDecimal("0.80"), Map.of("claude",
                new ProvidersProperties.EngineProperties(true, model, null, 2, 1, Duration.ofSeconds(90), prices))));
        CostCalculator.Cost cost = calc.cost(Engine.CLAUDE, a);

        System.out.println("model=" + a.modelVersion() + " latency=" + a.latency().toMillis() + "ms");
        System.out.println("searches=" + a.searchCount() + " queries=" + a.searchQueries());
        System.out.println("tokens in/out=" + a.usage().inputTokens() + "/" + a.usage().outputTokens()
                + " cost=CHF " + cost.chf());
        a.citations().forEach(c -> System.out.println("cite " + c.url() + " (" + c.title() + ")"));
        System.out.println(a.text());

        assertThat(a.text()).isNotBlank();
        assertThat(a.searchCount()).isBetween(0, 2);
    }
}
