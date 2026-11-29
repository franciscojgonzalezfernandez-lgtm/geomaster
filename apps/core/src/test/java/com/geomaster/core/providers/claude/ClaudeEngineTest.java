package com.geomaster.core.providers.claude;

import com.anthropic.core.ObjectMappers;
import com.anthropic.models.messages.Message;
import com.fasterxml.jackson.databind.JsonNode;
import com.geomaster.core.providers.AnswerRequest;
import com.geomaster.core.providers.ProviderAnswer;
import com.geomaster.core.providers.ProviderException;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Request shape and response mapping of the Claude engine (scan-engine T9), without network. */
class ClaudeEngineTest {

    static final AnswerRequest REQUEST = new AnswerRequest(
            "Welche Snowboardschule empfiehlst du am Flumserberg?", "de", "CH", "St. Gallen", 2);

    static Message message(String json) throws IOException {
        return ObjectMappers.jsonMapper().readValue(json, Message.class);
    }

    static Message fixture(String name) throws IOException {
        try (InputStream in = ClaudeEngineTest.class.getResourceAsStream("/providers/claude/" + name)) {
            return message(new String(in.readAllBytes(), StandardCharsets.UTF_8));
        }
    }

    static JsonNode body(AnswerRequest r, List<Message> paused) {
        return ObjectMappers.jsonMapper().valueToTree(ClaudeAdapter.answerParams("claude-sonnet-5-5", r, paused)._body());
    }

    @Test
    void requestAsksThePromptAsIsWithCappedLocatedWebSearch() {
        JsonNode b = body(REQUEST, List.of());

        assertThat(b.get("model").asText()).isEqualTo("claude-sonnet-5-5");
        assertThat(b.get("max_tokens").asLong()).isEqualTo(ClaudeAdapter.ANSWER_MAX_TOKENS);
        assertThat(b.path("system").isMissingNode()).as("no system prompt: consumer-like answer").isTrue();
        assertThat(b.at("/messages/0/role").asText()).isEqualTo("user");
        assertThat(b.at("/messages/0/content").asText()).isEqualTo(REQUEST.promptText());
        assertThat(b.at("/messages").size()).isEqualTo(1);

        JsonNode tool = b.at("/tools/0");
        assertThat(tool.get("type").asText()).isEqualTo("web_search_20250305");
        assertThat(tool.get("name").asText()).isEqualTo("web_search");
        assertThat(tool.get("max_uses").asLong()).as("FR-OPS-03").isEqualTo(2);
        assertThat(tool.at("/user_location/type").asText()).isEqualTo("approximate");
        assertThat(tool.at("/user_location/country").asText()).isEqualTo("CH");
        assertThat(tool.at("/user_location/region").asText()).isEqualTo("St. Gallen");
    }

    @Test
    void noLocationWithoutCountryAndNoRegionWhenBlank() {
        JsonNode none = body(new AnswerRequest("q", "en", null, null, 1), List.of());
        assertThat(none.at("/tools/0/user_location").isMissingNode()).isTrue();

        JsonNode countryOnly = body(new AnswerRequest("q", "en", "DE", " ", 1), List.of());
        assertThat(countryOnly.at("/tools/0/user_location/country").asText()).isEqualTo("DE");
        assertThat(countryOnly.at("/tools/0/user_location/region").isMissingNode()).isTrue();
    }

    @Test
    void mapsTextCitationsQueriesBilledSearchesUsageAndModelVersion() throws IOException {
        ProviderAnswer a = ClaudeAdapter.toAnswer(List.of(fixture("web-search-answer.json")), "claude-sonnet-5-5",
                Duration.ofMillis(4200));

        assertThat(a.text()).isEqualTo("Ich suche nach aktuellen Snowboardschulen am Flumserberg.\n\n"
                + "Am Flumserberg empfehle ich Ride Flumserberg, eine Snowboardschule mit Kursen für alle Niveaus. "
                + "Eine Alternative ist die Skischule Flumserberg.");
        assertThat(a.citations()).containsExactly(
                new ProviderAnswer.Citation("https://www.rideflumserberg.ch/", "Ride Flumserberg"),
                new ProviderAnswer.Citation("https://www.skischule-flumserberg.ch/kurse", "Kurse"));
        assertThat(a.searchQueries()).containsExactly("Snowboardschule Flumserberg");
        assertThat(a.searchCount()).isEqualTo(1);
        assertThat(a.usage()).isEqualTo(new ProviderAnswer.Usage(7400, 610));
        assertThat(a.model()).isEqualTo("claude-sonnet-5-5");
        assertThat(a.modelVersion()).isEqualTo("claude-sonnet-5-5-20261015");
        assertThat(a.searchSuggestionsHtml()).isNull();
        assertThat(a.latency()).isEqualTo(Duration.ofMillis(4200));
    }

    @Test
    void pausedTurnIsResumedWithThePartialContentAndUsageIsSummed() throws IOException {
        Message paused = message("""
                {"id":"msg_p","type":"message","role":"assistant","model":"claude-sonnet-5-5",
                 "content":[{"type":"server_tool_use","id":"srvtoolu_9","name":"web_search","input":{"query":"q1"}}],
                 "stop_reason":"pause_turn","stop_sequence":null,
                 "usage":{"input_tokens":100,"output_tokens":10,"server_tool_use":{"web_search_requests":1}}}
                """);
        JsonNode resumed = body(REQUEST, List.of(paused));
        assertThat(resumed.at("/messages").size()).isEqualTo(2);
        assertThat(resumed.at("/messages/1/role").asText()).isEqualTo("assistant");
        assertThat(resumed.at("/messages/1/content/0/type").asText()).isEqualTo("server_tool_use");
        assertThat(resumed.at("/messages/1/content/0/id").asText()).isEqualTo("srvtoolu_9");

        Message done = message("""
                {"id":"msg_d","type":"message","role":"assistant","model":"claude-sonnet-5-5",
                 "content":[{"type":"text","text":"Antwort."}],
                 "stop_reason":"end_turn","stop_sequence":null,
                 "usage":{"input_tokens":300,"output_tokens":50,"cache_read_input_tokens":20,
                          "server_tool_use":{"web_search_requests":1}}}
                """);
        ProviderAnswer a = ClaudeAdapter.toAnswer(List.of(paused, done), "claude-sonnet-5-5", Duration.ZERO);
        assertThat(a.text()).isEqualTo("Antwort.");
        assertThat(a.searchQueries()).containsExactly("q1");
        assertThat(a.searchCount()).isEqualTo(2);
        assertThat(a.usage()).isEqualTo(new ProviderAnswer.Usage(420, 60));
    }

    @Test
    void refusalAndEmptyAnswersFailWithoutRetry() throws IOException {
        Message refusal = message("""
                {"id":"m","type":"message","role":"assistant","model":"claude-sonnet-5-5","content":[],
                 "stop_reason":"refusal","stop_sequence":null,"usage":{"input_tokens":5,"output_tokens":0}}
                """);
        assertThatThrownBy(() -> ClaudeAdapter.toAnswer(List.of(refusal), "m", Duration.ZERO))
                .isInstanceOf(ProviderException.class)
                .hasMessageContaining("refused")
                .satisfies(e -> assertThat(((ProviderException) e).retryable()).isFalse());

        Message empty = message("""
                {"id":"m","type":"message","role":"assistant","model":"claude-sonnet-5-5",
                 "content":[{"type":"text","text":"  "}],
                 "stop_reason":"max_tokens","stop_sequence":null,"usage":{"input_tokens":5,"output_tokens":8000}}
                """);
        assertThatThrownBy(() -> ClaudeAdapter.toAnswer(List.of(empty), "m", Duration.ZERO))
                .isInstanceOf(ProviderException.class)
                .hasMessageContaining("max_tokens");
    }

    @Test
    void searchCountFallsBackToVisibleCallsWhenUsageHasNoServerToolCounter() throws IOException {
        Message m = message("""
                {"id":"m","type":"message","role":"assistant","model":"claude-sonnet-5-5",
                 "content":[{"type":"server_tool_use","id":"s1","name":"web_search","input":{"query":"a"}},
                            {"type":"server_tool_use","id":"s2","name":"web_search","input":{"query":"b"}},
                            {"type":"text","text":"ok"}],
                 "stop_reason":"end_turn","stop_sequence":null,"usage":{"input_tokens":1,"output_tokens":1}}
                """);
        assertThat(ClaudeAdapter.toAnswer(List.of(m), "m", Duration.ZERO).searchCount()).isEqualTo(2);
    }
}
