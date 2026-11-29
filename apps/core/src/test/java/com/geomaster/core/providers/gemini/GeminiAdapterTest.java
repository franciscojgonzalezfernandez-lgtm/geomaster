package com.geomaster.core.providers.gemini;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.geomaster.core.providers.ProviderAnswer;
import com.geomaster.core.providers.ProviderException;
import com.google.genai.types.GenerateContentConfig;
import com.google.genai.types.GenerateContentResponse;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Map;
import org.junit.jupiter.api.Test;

/** Contract tests for the Gemini adapter against handwritten generateContent payloads. No network. */
class GeminiAdapterTest {

    private static final Map<String, String> REDIRECTS = Map.of(
            "https://vertexaisearch.cloud.google.com/grounding-api-redirect/AAA111", "https://www.rideflumserberg.ch/",
            "https://vertexaisearch.cloud.google.com/grounding-api-redirect/BBB222", "https://www.skischule-flumserberg.ch/kurse",
            "https://vertexaisearch.cloud.google.com/grounding-api-redirect/CCC333", "https://www.rideflumserberg.ch/");
    private static final RedirectResolver FAKE = url -> REDIRECTS.getOrDefault(url, url);

    private static String json(String name) throws IOException {
        try (InputStream in = GeminiAdapterTest.class.getResourceAsStream("/providers/gemini/" + name)) {
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    private static GenerateContentResponse fixture(String name) throws IOException {
        return GenerateContentResponse.fromJson(json(name));
    }

    @Test
    void mapsTextCitationsSearchesSuggestionsUsageAndModelVersion() throws IOException {
        ProviderAnswer a = GeminiAdapter.toAnswer(fixture("grounded-answer.json"), "gemini-3.8-flash",
                Duration.ofMillis(900), FAKE);

        assertThat(a.text()).startsWith("Am Flumserberg ist **Ride Flumserberg** eine beliebte Snowboardschule mit Kursen")
                .doesNotContain("The user asks"); // thought summaries are not part of the answer
        assertThat(a.citations()).extracting(ProviderAnswer.Citation::url)
                .containsExactly("https://www.rideflumserberg.ch/", "https://www.skischule-flumserberg.ch/kurse");
        assertThat(a.citations().getFirst().title()).isEqualTo("rideflumserberg.ch");
        assertThat(a.searchQueries()).containsExactly("Snowboardschule Flumserberg", "Flumserberg snowboard lessons");
        assertThat(a.searchCount()).isEqualTo(2);
        assertThat(a.searchSuggestionsHtml()).contains("Snowboardschule Flumserberg").startsWith("<style>");
        // input = prompt + tool-use prompt; output = answer + thinking (billed as output)
        assertThat(a.usage()).isEqualTo(new ProviderAnswer.Usage(14 + 2100, 120 + 380));
        assertThat(a.model()).isEqualTo("gemini-3.8-flash");
        assertThat(a.modelVersion()).isEqualTo("gemini-3.8-flash-001");
        assertThat(a.latency()).isEqualTo(Duration.ofMillis(900));
    }

    @Test
    void keepsRedirectUrlWhenItCannotBeResolved() throws IOException {
        ProviderAnswer a = GeminiAdapter.toAnswer(fixture("grounded-answer.json"), "gemini-3.8-flash",
                Duration.ZERO, RedirectResolver.IDENTITY);
        assertThat(a.citations()).hasSize(3)
                .allSatisfy(c -> assertThat(c.url()).startsWith("https://vertexaisearch.cloud.google.com/"));
    }

    @Test
    void answerWithoutGroundingHasNoCitationsNorSuggestions() throws IOException {
        String json = json("grounded-answer.json").replaceAll("(?s),\\s*\"groundingMetadata\": \\{.*?\\n      \\}", "");
        assertThat(json).doesNotContain("groundingMetadata");

        ProviderAnswer a = GeminiAdapter.toAnswer(GenerateContentResponse.fromJson(json), "gemini-3.8-flash",
                Duration.ZERO, FAKE);
        assertThat(a.text()).isNotBlank();
        assertThat(a.citations()).isEmpty();
        assertThat(a.searchQueries()).isEmpty();
        assertThat(a.searchCount()).isZero();
        assertThat(a.searchSuggestionsHtml()).isNull();
    }

    @Test
    void fallsBackToRequestedModelWithoutModelVersion() throws IOException {
        String json = json("grounded-answer.json").replace("\"modelVersion\": \"gemini-3.8-flash-001\",", "");
        ProviderAnswer a = GeminiAdapter.toAnswer(GenerateContentResponse.fromJson(json), "gemini-3.8-flash",
                Duration.ZERO, FAKE);
        assertThat(a.modelVersion()).isEqualTo("gemini-3.8-flash");
    }

    @Test
    void blockedPromptFailsWithoutRetry() {
        var r = GenerateContentResponse.fromJson("""
                {"promptFeedback": {"blockReason": "SAFETY"}}""");
        assertThatThrownBy(() -> GeminiAdapter.toAnswer(r, "gemini-3.8-flash", Duration.ZERO, FAKE))
                .isInstanceOf(ProviderException.class)
                .hasMessageContaining("blocked")
                .satisfies(e -> assertThat(((ProviderException) e).retryable()).isFalse());
    }

    @Test
    void emptyAnswerFailsWithoutRetry() {
        var r = GenerateContentResponse.fromJson("""
                {"candidates": [{"content": {"parts": [{"text": "thinking only", "thought": true}]},
                                 "finishReason": "MAX_TOKENS"}]}""");
        assertThatThrownBy(() -> GeminiAdapter.toAnswer(r, "gemini-3.8-flash", Duration.ZERO, FAKE))
                .isInstanceOf(ProviderException.class)
                .hasMessageContaining("no answer")
                .hasMessageContaining("MAX_TOKENS")
                .satisfies(e -> assertThat(((ProviderException) e).retryable()).isFalse());
    }

    @Test
    void noCandidatesFailsWithoutRetry() {
        var r = GenerateContentResponse.fromJson("{}");
        assertThatThrownBy(() -> GeminiAdapter.toAnswer(r, "gemini-3.8-flash", Duration.ZERO, FAKE))
                .isInstanceOf(ProviderException.class)
                .hasMessageContaining("no candidates");
    }

    @Test
    void requestEnablesGoogleSearchGroundingOnly() {
        GenerateContentConfig config = GeminiAdapter.config();
        assertThat(config.tools()).hasValueSatisfying(tools -> {
            assertThat(tools).hasSize(1);
            assertThat(tools.getFirst().googleSearch()).isPresent();
        });
        assertThat(config.systemInstruction()).isEmpty(); // prompt goes as-is, like the consumer app
    }

    @Test
    void recognisesOnlyGroundingRedirects() {
        assertThat(RedirectResolver.isGroundingRedirect(
                "https://vertexaisearch.cloud.google.com/grounding-api-redirect/AAA111")).isTrue();
        assertThat(RedirectResolver.isGroundingRedirect("https://vertexaisearch.cloud.google.com/other")).isFalse();
        assertThat(RedirectResolver.isGroundingRedirect("https://www.rideflumserberg.ch/")).isFalse();
        assertThat(RedirectResolver.isGroundingRedirect("not a url")).isFalse();
        // anything that is not a grounding redirect is returned without a request
        assertThat(RedirectResolver.http(Duration.ofSeconds(1)).resolve("https://www.rideflumserberg.ch/"))
                .isEqualTo("https://www.rideflumserberg.ch/");
    }
}
