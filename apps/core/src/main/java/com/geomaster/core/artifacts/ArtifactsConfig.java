package com.geomaster.core.artifacts;

import com.geomaster.core.budget.BudgetGuard;
import com.geomaster.core.plans.Plans;
import com.geomaster.core.providers.CostCalculator;
import com.geomaster.core.providers.EmbeddingProvider;
import com.geomaster.core.providers.Engine;
import com.geomaster.core.providers.OpenAiEmbeddingProvider;
import com.geomaster.core.providers.ProvidersProperties;
import com.geomaster.core.rag.Chunker;
import com.geomaster.core.rag.Embeddings;
import com.geomaster.core.rag.GuardedFetcher;
import com.geomaster.core.rag.HybridRetriever;
import com.geomaster.core.rag.IndexJob;
import com.geomaster.core.rag.IndexRepository;
import com.geomaster.core.rag.IndexWorker;
import com.geomaster.core.rag.IndexWorkerProperties;
import com.geomaster.core.rag.RagProperties;
import com.geomaster.core.rag.SiteCrawler;
import com.openai.client.okhttp.OpenAIOkHttpClient;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.simple.JdbcClient;

import java.time.Duration;
import java.util.function.Supplier;

/**
 * Artifacts and RAG wiring (artifacts design). The embedding provider exists only while
 * {@code geomaster.rag.enabled=true}; so do the index worker (T4) and the retriever (T5); the generator (T6) gets its bean with the service and API in T7.
 */
@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties({RagProperties.class, IndexWorkerProperties.class, ArtifactProperties.class})
public class ArtifactsConfig {

    /** OpenAI embeddings (T2 eval picks the model); reuses {@code OPENAI_API_KEY}, fails fast without it. */
    @Bean
    @ConditionalOnProperty(prefix = "geomaster.rag", name = "enabled", havingValue = "true")
    EmbeddingProvider embeddingProvider(ProvidersProperties providers, RagProperties rag) {
        ProvidersProperties.EngineProperties openai = providers.engine(Engine.OPENAI);
        if (!openai.hasApiKey()) {
            throw new IllegalStateException("geomaster.rag is enabled but OPENAI_API_KEY is not set");
        }
        return new OpenAiEmbeddingProvider(OpenAIOkHttpClient.builder()
                .apiKey(openai.apiKey())
                .timeout(Duration.ofSeconds(60))
                .maxRetries(0) // the index queue owns retries (ADR-0004)
                .build(), rag.embeddingModel(), rag.embeddingDimensions());
    }

    @Bean
    @ConditionalOnProperty(prefix = "geomaster.rag", name = "enabled", havingValue = "true")
    Embeddings embeddings(EmbeddingProvider provider, RagProperties rag, CostCalculator costs, JdbcClient db) {
        return new Embeddings(provider, rag, costs, db);
    }

    /** Reads client sites and cited pages into the index (T4). */
    @Bean
    @ConditionalOnProperty(prefix = "geomaster.rag", name = "enabled", havingValue = "true")
    IndexWorker indexWorker(IndexRepository pages, Plans plans, RagProperties rag, IndexWorkerProperties worker,
                            Embeddings embeddings, BudgetGuard budget) {
        GuardedFetcher fetcher = GuardedFetcher.http(worker.fetchTimeout());
        Supplier<SiteCrawler> crawlers = () -> new SiteCrawler(fetcher);
        return new IndexWorker(new IndexJob(pages, plans, rag, crawlers), pages, crawlers,
                new Chunker(rag.chunkMinTokens(), rag.chunkMaxTokens()), embeddings, rag.embeddingModel(), budget, plans, worker);
    }

    /** Picks the chunks an artifact is written from (T5). */
    @Bean
    @ConditionalOnProperty(prefix = "geomaster.rag", name = "enabled", havingValue = "true")
    HybridRetriever hybridRetriever(Embeddings embeddings, JdbcClient db, RagProperties rag,
                                    @Value("${geomaster.rag.cross-language-fallback:true}") boolean crossLanguageFallback) {
        return new HybridRetriever(embeddings, db, rag.embeddingModel(), rag.maxChunks(), crossLanguageFallback);
    }
}
