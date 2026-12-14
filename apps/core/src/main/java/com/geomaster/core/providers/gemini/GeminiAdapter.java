package com.geomaster.core.providers.gemini;

import com.geomaster.core.providers.AnswerRequest;
import com.geomaster.core.providers.Engine;
import com.geomaster.core.providers.ProviderAdapter;
import com.geomaster.core.providers.ProviderAnswer;
import com.geomaster.core.providers.ProviderException;
import com.google.genai.Client;
import com.google.genai.errors.ApiException;
import com.google.genai.errors.GenAiIOException;
import com.google.genai.types.Candidate;
import com.google.genai.types.Content;
import com.google.genai.types.FinishReason;
import com.google.genai.types.GenerateContentConfig;
import com.google.genai.types.GenerateContentResponse;
import com.google.genai.types.GenerateContentResponseUsageMetadata;
import com.google.genai.types.GoogleSearch;
import com.google.genai.types.GroundingChunk;
import com.google.genai.types.GroundingMetadata;
import com.google.genai.types.Part;
import com.google.genai.types.SearchEntryPoint;
import com.google.genai.types.Tool;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Gemini engine over the official Google Gen AI Java SDK (ADR-0007): Gemini Developer API with
 * Grounding with Google Search (FR-SCN-01).
 *
 * <p>The prompt is sent as-is, with no system instructions, so the answer resembles what a user of the
 * consumer app would get. The SDK's own retries are disabled by the client config: the scan queue owns
 * retries and backoff (REQ-10).
 *
 * <p>Provider limits, handled as follows:
 * <ul>
 *   <li>Google Search grounding has no per-call search cap and no user-location parameter, so
 *       {@link AnswerRequest#maxSearches()}, country and region are not sent. The model decides how many
 *       queries to run; the per-plan answer limits and the budget guard still apply (FR-OPS-02/03).</li>
 *   <li>{@code generateContent} does not return the billed query count. {@code webSearchQueries} is the
 *       closest signal Google exposes and is used as {@code searchCount}; the real bill can be higher.</li>
 *   <li>Grounding chunk URIs are {@code vertexaisearch.cloud.google.com} redirects. They are resolved to
 *       the source URL by {@link RedirectResolver} so cited domains are the real ones (FR-DSH-04).</li>
 *   <li>{@code searchEntryPoint.renderedContent} (Google Search Suggestions) is stored so the UI can show
 *       it next to the answer, as Google's terms require (REQ-13, FR-SCN-07).</li>
 * </ul>
 */
public final class GeminiAdapter implements ProviderAdapter {

    private final Client client;
    private final String model;
    private final RedirectResolver resolver;

    public GeminiAdapter(Client client, String model, RedirectResolver resolver) {
        this.client = client;
        this.model = model;
        this.resolver = resolver;
    }

    @Override
    public Engine engine() {
        return Engine.GEMINI;
    }

    @Override
    public ProviderAnswer answerWithSearch(AnswerRequest request) {
        long started = System.nanoTime();
        GenerateContentResponse response;
        try {
            response = client.models.generateContent(model, request.promptText(), config());
        } catch (ApiException e) {
            // Never propagate the provider's message: it may echo the prompt.
            if (e.code() == 402) {
                // Prepaid credits ran out: heals only with a top-up, not with a retry.
                throw ProviderException.outOfCredit("HTTP 402: gemini " + statusOf(e), e);
            }
            throw ProviderException.fromStatus(e.code(), "gemini " + statusOf(e), e);
        } catch (GenAiIOException e) {
            throw new ProviderException("gemini I/O error: " + e.getClass().getSimpleName(), true, e);
        }
        return toAnswer(response, model, Duration.ofNanos(System.nanoTime() - started), resolver);
    }

    static GenerateContentConfig config() {
        return GenerateContentConfig.builder()
                .tools(Tool.builder().googleSearch(GoogleSearch.builder()))
                .build();
    }

    private static String statusOf(ApiException e) {
        String status = e.status();
        return status == null || status.isBlank() ? "error" : status;
    }

    /** Maps a generateContent result; package-private so fixture tests run without network. */
    static ProviderAnswer toAnswer(GenerateContentResponse response, String requestedModel, Duration latency,
                                   RedirectResolver resolver) {
        response.promptFeedback().flatMap(f -> f.blockReason()).ifPresent(reason -> {
            throw new ProviderException("gemini prompt blocked: " + reason, false, null);
        });

        Candidate candidate = response.candidates()
                .flatMap(list -> list.stream().findFirst())
                .orElseThrow(() -> new ProviderException("gemini returned no candidates", false, null));

        String text = answerText(candidate);
        if (text.isEmpty()) {
            String reason = candidate.finishReason().map(FinishReason::toString).orElse("no text output");
            throw new ProviderException("gemini returned no answer: " + reason, false, null);
        }

        Optional<GroundingMetadata> grounding = candidate.groundingMetadata();
        List<String> queries = grounding.flatMap(GroundingMetadata::webSearchQueries).orElse(List.of());
        String suggestions = grounding.flatMap(GroundingMetadata::searchEntryPoint)
                .flatMap(SearchEntryPoint::renderedContent)
                .filter(html -> !html.isBlank())
                .orElse(null);

        Map<String, ProviderAnswer.Citation> citations = new LinkedHashMap<>();
        for (GroundingChunk chunk : grounding.flatMap(GroundingMetadata::groundingChunks).orElse(List.of())) {
            chunk.web().ifPresent(web -> web.uri().ifPresent(uri -> {
                String url = resolver.resolve(uri);
                // Gemini's chunk title is the source domain, not the page title; keep it as the best label.
                String title = web.title().or(web::domain).orElse(null);
                citations.putIfAbsent(url, new ProviderAnswer.Citation(url, title));
            }));
        }

        ProviderAnswer.Usage usage = response.usageMetadata()
                .map(GeminiAdapter::usage)
                .orElse(new ProviderAnswer.Usage(0, 0));

        return new ProviderAnswer(
                text,
                List.copyOf(citations.values()),
                queries,
                queries.size(),
                usage,
                requestedModel,
                response.modelVersion().filter(v -> !v.isBlank()).orElse(requestedModel),
                suggestions,
                latency);
    }

    /** Visible answer text: every text part except the model's thought summaries. */
    private static String answerText(Candidate candidate) {
        List<String> texts = new ArrayList<>();
        for (Part part : candidate.content().flatMap(Content::parts).orElse(List.of())) {
            if (part.thought().orElse(false)) {
                continue;
            }
            part.text().filter(t -> !t.isBlank()).ifPresent(texts::add);
        }
        return String.join("", texts).strip();
    }

    /**
     * Billed tokens: input = prompt + tool-use prompt (search results fed back to the model); output =
     * answer + thinking, which Google bills at the output rate.
     */
    static ProviderAnswer.Usage usage(GenerateContentResponseUsageMetadata u) {
        long input = u.promptTokenCount().orElse(0) + u.toolUsePromptTokenCount().orElse(0);
        long output = u.candidatesTokenCount().orElse(0) + u.thoughtsTokenCount().orElse(0);
        return new ProviderAnswer.Usage(input, output);
    }
}
