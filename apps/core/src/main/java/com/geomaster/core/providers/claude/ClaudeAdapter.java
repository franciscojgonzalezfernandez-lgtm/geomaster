package com.geomaster.core.providers.claude;

import com.anthropic.client.AnthropicClient;
import com.anthropic.core.JsonValue;
import com.anthropic.errors.AnthropicIoException;
import com.anthropic.errors.AnthropicServiceException;
import com.anthropic.models.messages.CacheControlEphemeral;
import com.anthropic.models.messages.ContentBlock;
import com.anthropic.models.messages.ContentBlockParam;
import com.anthropic.models.messages.DocumentBlockParam;
import com.anthropic.models.messages.JsonOutputFormat;
import com.anthropic.models.messages.Message;
import com.anthropic.models.messages.MessageCreateParams;
import com.anthropic.models.messages.OutputConfig;
import com.anthropic.models.messages.PlainTextSource;
import com.anthropic.models.messages.ServerToolUseBlock;
import com.anthropic.models.messages.StopReason;
import com.anthropic.models.messages.TextCitation;
import com.anthropic.models.messages.TextBlockParam;
import com.anthropic.models.messages.ThinkingConfigAdaptive;
import com.anthropic.models.messages.ThinkingConfigDisabled;
import com.anthropic.models.messages.UserLocation;
import com.anthropic.models.messages.WebSearchTool20250305;
import com.geomaster.core.providers.AnswerRequest;
import com.geomaster.core.providers.Engine;
import com.geomaster.core.providers.ProviderAdapter;
import com.geomaster.core.providers.ProviderAnswer;
import com.geomaster.core.providers.ProviderException;
import com.geomaster.core.providers.StructuredRequest;
import com.geomaster.core.providers.StructuredResult;

import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Claude over the official Anthropic Java SDK (ADR-0007). It is both the Claude engine of a scan
 * (scan-engine T9: Messages API with the basic {@code web_search_20250305} server tool, an approximate user location
 * and {@code max_uses} as the per-call search cap, FR-SCN-01, FR-OPS-03) and the structured extractor
 * (extraction-analysis T4).
 *
 * <p>Not {@code web_search_20260209}: its dynamic filtering runs the searches inside generated code, so
 * the answer carries no citations, and in a live probe (2026-11-29) it cost 2–3× more input tokens and
 * wasted searches on failing scripts.
 *
 * <p>Like the other engines, the prompt is sent as-is with no system prompt, so the answer resembles
 * what a user of the consumer app would get. The SDK's own retries are off: the scan queue owns
 * retries and backoff (REQ-10).
 */
public final class ClaudeAdapter implements ProviderAdapter {

    /** Output cap per engine call: room for adaptive thinking plus a long answer. */
    static final long ANSWER_MAX_TOKENS = 8_000;
    /**
     * A server-tool loop that hits its iteration limit ends with {@code pause_turn}; the request is
     * re-sent with the partial turn so the server resumes. Bounded so a stuck loop cannot run up cost.
     */
    static final int MAX_CONTINUATIONS = 3;

    private final AnthropicClient client;
    /** Engine model; {@code null} when the adapter only serves extraction (the request names the model). */
    private final String model;

    /** Extraction only: every {@link StructuredRequest} carries its model. */
    public ClaudeAdapter(AnthropicClient client) {
        this(client, null);
    }

    public ClaudeAdapter(AnthropicClient client, String model) {
        this.client = client;
        this.model = model;
    }

    @Override
    public Engine engine() {
        return Engine.CLAUDE;
    }

    @Override
    public ProviderAnswer answerWithSearch(AnswerRequest request) {
        if (model == null) {
            throw new IllegalStateException("ClaudeAdapter built for extraction only has no engine model");
        }
        long started = System.nanoTime();
        List<Message> turns = new ArrayList<>();
        MessageCreateParams params = answerParams(model, request, List.of());
        while (true) {
            Message message = create(params);
            turns.add(message);
            boolean paused = message.stopReason().filter(StopReason.PAUSE_TURN::equals).isPresent();
            if (!paused || turns.size() > MAX_CONTINUATIONS) {
                break;
            }
            params = answerParams(model, request, turns);
        }
        return toAnswer(turns, model, Duration.ofNanos(System.nanoTime() - started));
    }

    /**
     * The engine request. {@code paused} holds earlier responses of this turn that ended with
     * {@code pause_turn}; they are sent back as assistant content so the server resumes the turn.
     */
    static MessageCreateParams answerParams(String model, AnswerRequest request, List<Message> paused) {
        WebSearchTool20250305.Builder search = WebSearchTool20250305.builder().maxUses((long) request.maxSearches());
        if (request.country() != null) {
            UserLocation.Builder location = UserLocation.builder().country(request.country());
            if (request.region() != null && !request.region().isBlank()) {
                location.region(request.region());
            }
            search.userLocation(location.build());
        }
        MessageCreateParams.Builder b = MessageCreateParams.builder()
                .model(model)
                .maxTokens(ANSWER_MAX_TOKENS)
                .addTool(search.build())
                .addUserMessage(request.promptText());
        if (!paused.isEmpty()) {
            List<ContentBlockParam> partial = new ArrayList<>();
            for (Message m : paused) {
                m.content().forEach(block -> partial.add(block.toParam()));
            }
            b.addAssistantMessageOfContentBlockParams(partial);
        }
        return b.build();
    }

    private Message create(MessageCreateParams params) {
        try {
            return client.messages().create(params);
        } catch (AnthropicServiceException e) {
            // Never propagate the body: it may echo the request.
            String detail = e.errorType().map(Object::toString).orElse("error");
            if (e.statusCode() == 400 && String.valueOf(e.getMessage()).contains("credit balance")) {
                // Read, never stored: the body only tells a top-up apart from a bad request.
                throw ProviderException.outOfCredit("HTTP 400: claude " + detail + "/credit_balance", e);
            }
            throw ProviderException.fromStatus(e.statusCode(), "claude " + detail, e);
        } catch (AnthropicIoException e) {
            throw new ProviderException("claude I/O error: " + e.getClass().getSimpleName(), true, e);
        }
    }

    /**
     * Maps the responses of one turn (one, or several when the server paused); package-private so
     * fixture tests run without network.
     */
    static ProviderAnswer toAnswer(List<Message> turns, String requestedModel, Duration latency) {
        StringBuilder text = new StringBuilder();
        Map<String, ProviderAnswer.Citation> citations = new LinkedHashMap<>();
        List<String> queries = new ArrayList<>();
        long inputTokens = 0;
        long outputTokens = 0;
        long billedSearches = 0;
        boolean searchesReported = false;
        Message last = turns.getLast();

        for (Message m : turns) {
            inputTokens += m.usage().inputTokens()
                    + m.usage().cacheReadInputTokens().orElse(0L)
                    + m.usage().cacheCreationInputTokens().orElse(0L);
            outputTokens += m.usage().outputTokens();
            var serverTools = m.usage().serverToolUse();
            if (serverTools.isPresent()) {
                searchesReported = true;
                billedSearches += serverTools.get().webSearchRequests();
            }
            for (ContentBlock block : m.content()) {
                block.text().ifPresent(t -> {
                    // Claude splits a cited answer into many adjacent text blocks; they carry their own spacing.
                    text.append(t.text());
                    for (TextCitation c : t.citations().orElse(List.of())) {
                        c.webSearchResultLocation().ifPresent(w -> citations.putIfAbsent(w.url(),
                                new ProviderAnswer.Citation(w.url(), w.title().orElse(null))));
                    }
                });
                block.serverToolUse()
                        .filter(use -> use.name().equals(ServerToolUseBlock.Name.WEB_SEARCH))
                        .flatMap(ClaudeAdapter::searchQuery)
                        .ifPresent(queries::add);
            }
        }

        String stop = last.stopReason().map(StopReason::asString).orElse("unknown");
        if (StopReason.REFUSAL.asString().equals(stop)) {
            throw new ProviderException("claude refused to answer", false, null);
        }
        String answer = text.toString().strip();
        if (answer.isEmpty()) {
            throw new ProviderException("claude returned no answer: " + stop, false, null);
        }

        // Billing counts search requests; the usage counter is authoritative, the visible calls a fallback.
        int searchCount = searchesReported ? Math.toIntExact(billedSearches) : queries.size();
        return new ProviderAnswer(
                answer,
                List.copyOf(citations.values()),
                queries,
                searchCount,
                new ProviderAnswer.Usage(inputTokens, outputTokens),
                requestedModel,
                last.model().asString(),
                null,
                latency);
    }

    @Override
    public StructuredResult extractStructured(StructuredRequest request) {
        MessageCreateParams params = params(request);
        long started = System.nanoTime();
        Message message;
        try {
            message = client.messages().create(params);
        } catch (AnthropicServiceException e) {
            // Never propagate the body: it may echo the request.
            String detail = e.errorType().map(Object::toString).orElse("error");
            throw ProviderException.fromStatus(e.statusCode(), "claude " + detail, e);
        } catch (AnthropicIoException e) {
            throw new ProviderException("claude I/O error: " + e.getClass().getSimpleName(), true, e);
        }
        return toResult(message, request.model(), Duration.ofNanos(System.nanoTime() - started));
    }

    /** The {@code query} a web search call ran, read leniently: the input is free-form JSON. */
    static Optional<String> searchQuery(ServerToolUseBlock use) {
        Optional<Map<String, JsonValue>> input = use._input().asObject();
        return input.map(m -> m.get("query")).flatMap(q -> q.asString());
    }

    /**
     * Models that answer {@code thinking: {type: "disabled"}} with a 400: Claude Opus 5.5, Claude Sonnet 5.5
     * and the Fable / Mythos line. Config with that pair fails at boot instead of at the first call.
     */
    public static boolean rejectsDisabledThinking(String model) {
        return model != null && (model.startsWith("claude-sonnet-5-5") || model.startsWith("claude-opus-5-5")
                || model.startsWith("claude-fable-") || model.startsWith("claude-mythos-"));
    }

    static MessageCreateParams params(StructuredRequest r) {
        JsonOutputFormat.Schema.Builder schema = JsonOutputFormat.Schema.builder();
        for (Map.Entry<String, Object> e : r.schema().entrySet()) {
            schema.putAdditionalProperty(e.getKey(), JsonValue.from(e.getValue()));
        }
        MessageCreateParams.Builder b = MessageCreateParams.builder()
                .model(r.model())
                .maxTokens(r.maxTokens())
                .systemOfTextBlockParams(List.of(TextBlockParam.builder()
                        .text(r.system())
                        .cacheControl(CacheControlEphemeral.builder().build())
                        .build()))
                .addUserMessageOfContentBlockParams(List.of(
                        ContentBlockParam.ofDocument(DocumentBlockParam.builder()
                                .source(PlainTextSource.builder().data(r.document()).build())
                                .title(r.documentTitle())
                                .build()),
                        ContentBlockParam.ofText(TextBlockParam.builder().text(r.instruction()).build())))
                .outputConfig(OutputConfig.builder()
                        .effort(OutputConfig.Effort.of(r.effort()))
                        .format(JsonOutputFormat.builder().schema(schema.build()).build())
                        .build());
        if ("disabled".equals(r.thinking())) {
            b.thinking(ThinkingConfigDisabled.builder().build());
        } else {
            b.thinking(ThinkingConfigAdaptive.builder().build());
        }
        return b.build();
    }

    /** Maps a Messages API result; package-private so fixture tests run without network. */
    static StructuredResult toResult(Message message, String requestedModel, Duration latency) {
        StringBuilder json = new StringBuilder();
        message.content().forEach(block -> block.text().ifPresent(t -> json.append(t.text())));
        String stop = message.stopReason().map(s -> s.asString()).orElse("unknown");
        return new StructuredResult(json.toString(), stop, requestedModel, message.model().asString(),
                message.usage().inputTokens(), message.usage().outputTokens(), latency);
    }
}
