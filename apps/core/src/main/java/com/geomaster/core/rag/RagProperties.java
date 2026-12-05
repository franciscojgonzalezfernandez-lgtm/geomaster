package com.geomaster.core.rag;

import com.geomaster.core.providers.ProvidersProperties;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * {@code geomaster.rag.*} (artifacts design, ADR-0008). Index sizes and refresh are operating limits,
 * not plan limits: whether a project is indexed at all comes from {@code artifactsPerMonth} in
 * {@code plans.json} (REQ-1).
 *
 * @param enabled             run the index jobs (off until the crawler and workers land, T3/T4)
 * @param maxOwnPages         pages of the client's site indexed per project (REQ-1)
 * @param maxCitedPages       most-cited third-party pages indexed per analysed scan (REQ-2)
 * @param refreshDays         a page indexed more recently than this is not fetched again (REQ-1, REQ-2)
 * @param maxChunks           chunks handed to the generator per artifact (REQ-7)
 * @param chunkMinTokens      shorter sections are merged with the next one (REQ-4)
 * @param chunkMaxTokens      longer sections are split on paragraphs (REQ-4)
 * @param embeddingModel      embedding model, chosen by the T2 retrieval eval (REQ-8)
 * @param embeddingDimensions must equal the {@code rag_chunk.embedding} column width
 * @param embeddingPrices     USD list price of the embedding model, recorded with each call (REQ-6);
 *                            required when {@code enabled}
 */
@ConfigurationProperties("geomaster.rag")
public record RagProperties(Boolean enabled, Integer maxOwnPages, Integer maxCitedPages, Integer refreshDays,
                            Integer maxChunks, Integer chunkMinTokens, Integer chunkMaxTokens,
                            String embeddingModel, Integer embeddingDimensions,
                            ProvidersProperties.Prices embeddingPrices) {

    /** Width of {@code rag_chunk.embedding} in {@code V13__rag_artifacts.sql}. */
    public static final int COLUMN_DIMENSIONS = 1536;

    public RagProperties {
        enabled = enabled != null && enabled;
        maxOwnPages = maxOwnPages == null ? 40 : maxOwnPages;
        maxCitedPages = maxCitedPages == null ? 25 : maxCitedPages;
        refreshDays = refreshDays == null ? 7 : refreshDays;
        maxChunks = maxChunks == null ? 8 : maxChunks;
        chunkMinTokens = chunkMinTokens == null ? 300 : chunkMinTokens;
        chunkMaxTokens = chunkMaxTokens == null ? 600 : chunkMaxTokens;
        embeddingModel = embeddingModel == null || embeddingModel.isBlank() ? "text-embedding-3-small" : embeddingModel;
        embeddingDimensions = embeddingDimensions == null ? COLUMN_DIMENSIONS : embeddingDimensions;
        if (maxOwnPages < 1 || maxCitedPages < 0 || refreshDays < 1 || maxChunks < 1) {
            throw new IllegalArgumentException(
                    "geomaster.rag: max-own-pages >= 1, max-cited-pages >= 0, refresh-days >= 1, max-chunks >= 1");
        }
        if (chunkMinTokens < 1 || chunkMaxTokens <= chunkMinTokens) {
            throw new IllegalArgumentException("geomaster.rag: 1 <= chunk-min-tokens < chunk-max-tokens");
        }
        if (embeddingDimensions != COLUMN_DIMENSIONS) {
            throw new IllegalArgumentException("geomaster.rag.embedding-dimensions must be " + COLUMN_DIMENSIONS
                    + " (rag_chunk.embedding); another width needs a migration and a re-embed");
        }
        if (enabled && embeddingPrices == null) {
            throw new IllegalArgumentException("geomaster.rag.embedding-prices.* is required when RAG is enabled");
        }
    }
}
