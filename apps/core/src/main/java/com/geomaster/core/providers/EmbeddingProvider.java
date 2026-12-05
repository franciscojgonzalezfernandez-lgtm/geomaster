package com.geomaster.core.providers;

import java.time.Duration;
import java.util.List;

/**
 * Text embeddings for the RAG index and its queries (artifacts REQ-4, ADR-0007/ADR-0008). Like
 * {@link ProviderAdapter}, only {@code apps/core} calls it; every call is recorded with model, tokens
 * and cost by the caller (REQ-6).
 */
public interface EmbeddingProvider {

    /** Why the texts are embedded; recorded with the call ({@code rag_embedding_call.purpose}). */
    enum Purpose {
        INDEX, QUERY;

        public String id() {
            return name().toLowerCase(java.util.Locale.ROOT);
        }
    }

    /**
     * One vector per input text, in input order.
     *
     * @param model       model id the provider reports
     * @param inputTokens billed input tokens over all batches
     */
    record EmbeddingResult(List<float[]> vectors, String model, long inputTokens, Duration latency) {
        public EmbeddingResult {
            vectors = List.copyOf(vectors);
        }
    }

    /** Model id sent to the provider. */
    String model();

    /** Vector width; equals {@code rag_chunk.embedding}. */
    int dimensions();

    /**
     * Embeds {@code texts} (empty in, empty out).
     *
     * @throws ProviderException on a provider error; {@link ProviderException#retryable()} as for answers
     */
    EmbeddingResult embed(List<String> texts, Purpose purpose);
}
