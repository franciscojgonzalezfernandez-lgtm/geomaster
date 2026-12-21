package com.geomaster.core.artifacts;

import com.geomaster.core.jobs.WorkSignal;
import com.geomaster.core.jobs.JobsProperties;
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
import com.geomaster.core.providers.claude.AnthropicClients;
import com.geomaster.core.providers.claude.ClaudeAdapter;
import com.geomaster.core.recommendations.RecommendationReadRepository;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.simple.JdbcClient;

import java.time.Duration;
import java.util.function.Supplier;

/**
 * Artifacts and RAG wiring (artifacts design). The embedding provider exists only while
 * {@code geomaster.rag.enabled=true}; so do the index worker (T4) and the retriever (T5). The generator
 * (T6) and the artifact worker (T7) exist while {@code geomaster.artifacts.enabled=true}; the API is always
 * mapped and answers 503 {@code artifacts_disabled} while it is off.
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
                            Embeddings embeddings, BudgetGuard budget, WorkSignal signal, JobsProperties jobs) {
        GuardedFetcher fetcher = GuardedFetcher.http(worker.fetchTimeout());
        Supplier<SiteCrawler> crawlers = () -> new SiteCrawler(fetcher);
        return new IndexWorker(new IndexJob(pages, plans, rag, crawlers), pages, crawlers,
                new Chunker(rag.chunkMinTokens(), rag.chunkMaxTokens()), embeddings, rag.embeddingModel(), budget, plans, worker,
                signal, jobs);
    }

    /** Picks the chunks an artifact is written from (T5). */
    @Bean
    @ConditionalOnProperty(prefix = "geomaster.rag", name = "enabled", havingValue = "true")
    HybridRetriever hybridRetriever(Embeddings embeddings, JdbcClient db, RagProperties rag,
                                    @Value("${geomaster.rag.cross-language-fallback:true}") boolean crossLanguageFallback) {
        return new HybridRetriever(embeddings, db, rag.embeddingModel(), rag.maxChunks(), crossLanguageFallback);
    }

    /** Writes artifacts with Claude (T6); reuses {@code ANTHROPIC_API_KEY}, fails fast without it. */
    @Bean
    @ConditionalOnExpression("${geomaster.artifacts.enabled:false} and ${geomaster.artifacts.worker-enabled:true}")
    ArtifactGenerator artifactGenerator(ArtifactProperties props, CostCalculator costs,
                                        @Value("${ANTHROPIC_API_KEY:}") String apiKey) {
        if (apiKey == null || apiKey.isBlank()) {
            throw new IllegalStateException("geomaster.artifacts is enabled but ANTHROPIC_API_KEY is not set");
        }
        return new ArtifactGenerator(new ClaudeAdapter(AnthropicClients.create(apiKey, Duration.ofSeconds(120))),
                props, costs);
    }

    /** Runs requested artifacts in the background (T7); without RAG the generator gets only answer quotes. */
    @Bean
    @ConditionalOnExpression("${geomaster.artifacts.enabled:false} and ${geomaster.artifacts.worker-enabled:true}")
    ArtifactWorker artifactWorker(ArtifactRepository artifacts, RecommendationReadRepository recommendations,
                                  ArtifactGenerator generator, ObjectProvider<HybridRetriever> retriever,
                                  WorkSignal signal, JobsProperties jobs) {
        return new ArtifactWorker(artifacts, recommendations, generator, retriever.getIfAvailable(), signal, jobs);
    }
}
