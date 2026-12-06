package com.geomaster.core.providers;

import com.openai.client.OpenAIClient;
import com.openai.errors.OpenAIIoException;
import com.openai.errors.OpenAIServiceException;
import com.openai.models.embeddings.CreateEmbeddingResponse;
import com.openai.models.embeddings.Embedding;
import com.openai.models.embeddings.EmbeddingCreateParams;

import java.time.Duration;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * OpenAI embeddings ({@code text-embedding-3-*}) over the official SDK, reduced to the column width
 * with the {@code dimensions} parameter. Inputs go in batches of {@value #BATCH}; the SDK's retries
 * are off, the index and artifact queues own retries (ADR-0004).
 */
public final class OpenAiEmbeddingProvider implements EmbeddingProvider {

    /** Inputs per request; far below the API limit (2048) and each chunk is at most ~600 tokens. */
    static final int BATCH = 96;

    private final OpenAIClient client;
    private final String model;
    private final int dimensions;

    public OpenAiEmbeddingProvider(OpenAIClient client, String model, int dimensions) {
        this.client = client;
        this.model = model;
        this.dimensions = dimensions;
    }

    @Override
    public String model() {
        return model;
    }

    @Override
    public int dimensions() {
        return dimensions;
    }

    @Override
    public EmbeddingResult embed(List<String> texts, Purpose purpose) {
        long started = System.nanoTime();
        List<float[]> vectors = new ArrayList<>(texts.size());
        long tokens = 0;
        String reported = model;
        for (int from = 0; from < texts.size(); from += BATCH) {
            List<String> batch = texts.subList(from, Math.min(texts.size(), from + BATCH));
            CreateEmbeddingResponse response = call(params(batch));
            vectors.addAll(toVectors(response, batch.size(), dimensions));
            tokens += response.usage().promptTokens();
            reported = response.model();
        }
        return new EmbeddingResult(vectors, reported, tokens, Duration.ofNanos(System.nanoTime() - started));
    }

    EmbeddingCreateParams params(List<String> batch) {
        // Blank inputs are rejected by the API; a single space keeps positions aligned.
        List<String> input = batch.stream().map(t -> t == null || t.isBlank() ? " " : t).toList();
        return EmbeddingCreateParams.builder().model(model).dimensions(dimensions).inputOfArrayOfStrings(input).build();
    }

    private CreateEmbeddingResponse call(EmbeddingCreateParams params) {
        try {
            return client.embeddings().create(params);
        } catch (OpenAIServiceException e) {
            // Never propagate the provider's body: it may echo the input text.
            String detail = e.type().orElse("error") + e.code().map(c -> "/" + c).orElse("");
            if (e.type().filter("insufficient_quota"::equals).isPresent()) {
                throw new ProviderException("openai embeddings " + detail, false, e);
            }
            throw ProviderException.fromStatus(e.statusCode(), "openai embeddings " + detail, e);
        } catch (OpenAIIoException e) {
            throw new ProviderException("openai embeddings I/O error: " + e.getClass().getSimpleName(), true, e);
        }
    }

    /** Vectors in input order; fails when the count or a width does not match. Package-private for tests. */
    static List<float[]> toVectors(CreateEmbeddingResponse response, int expected, int dimensions) {
        List<Embedding> data = response.data().stream().sorted(Comparator.comparingLong(Embedding::index)).toList();
        if (data.size() != expected) {
            throw new ProviderException("openai embeddings returned " + data.size() + " vectors for " + expected
                    + " inputs", false, null);
        }
        List<float[]> out = new ArrayList<>(expected);
        for (Embedding e : data) {
            List<Float> values = e.embedding();
            if (values.size() != dimensions) {
                throw new ProviderException("openai embeddings returned " + values.size() + " dimensions, expected "
                        + dimensions, false, null);
            }
            float[] v = new float[dimensions];
            for (int i = 0; i < dimensions; i++) {
                v[i] = values.get(i);
            }
            out.add(v);
        }
        return out;
    }
}
