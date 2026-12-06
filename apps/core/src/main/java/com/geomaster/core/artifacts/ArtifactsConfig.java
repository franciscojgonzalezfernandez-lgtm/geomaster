package com.geomaster.core.artifacts;

import com.geomaster.core.providers.CostCalculator;
import com.geomaster.core.providers.EmbeddingProvider;
import com.geomaster.core.providers.Engine;
import com.geomaster.core.providers.OpenAiEmbeddingProvider;
import com.geomaster.core.providers.ProvidersProperties;
import com.geomaster.core.rag.Embeddings;
import com.geomaster.core.rag.RagProperties;
import com.openai.client.okhttp.OpenAIOkHttpClient;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.simple.JdbcClient;

import java.time.Duration;

/**
 * Artifacts and RAG wiring (artifacts design). The embedding provider exists only while
 * {@code geomaster.rag.enabled=true}; the index workers, retriever, generator and API follow in T4–T7.
 */
@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties({RagProperties.class, ArtifactProperties.class})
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
}
