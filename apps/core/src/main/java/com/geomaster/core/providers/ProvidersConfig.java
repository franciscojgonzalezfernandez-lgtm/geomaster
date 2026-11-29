package com.geomaster.core.providers;

import com.geomaster.core.providers.claude.AnthropicClients;
import com.geomaster.core.providers.claude.ClaudeAdapter;
import com.geomaster.core.providers.gemini.GeminiAdapter;
import com.geomaster.core.providers.gemini.RedirectResolver;
import com.google.genai.Client;
import com.google.genai.types.HttpOptions;
import com.google.genai.types.HttpRetryOptions;
import com.openai.client.OpenAIClient;
import com.openai.client.okhttp.OpenAIOkHttpClient;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.time.Duration;

/** Provider configuration, cost calculation and the real engine adapters (enabled by configuration). */
@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(ProvidersProperties.class)
public class ProvidersConfig {

    @Bean
    CostCalculator costCalculator(ProvidersProperties props) {
        return new CostCalculator(props);
    }

    /**
     * Real provider adapters. Tests that plug {@link FakeAdapter}s set
     * {@code geomaster.providers.real-adapters=false} so no real client is created.
     */
    @Configuration(proxyBeanMethods = false)
    @ConditionalOnProperty(prefix = "geomaster.providers", name = "real-adapters", havingValue = "true", matchIfMissing = true)
    static class RealAdapters {

        /** ChatGPT engine; registered only when enabled, and then a key is mandatory (fail fast). */
        @Bean
        @ConditionalOnProperty(prefix = "geomaster.providers.engines.openai", name = "enabled", havingValue = "true")
        OpenAiAdapter openAiAdapter(ProvidersProperties props) {
            ProvidersProperties.EngineProperties p = props.engine(Engine.OPENAI);
            if (!p.hasApiKey()) {
                throw new IllegalStateException("geomaster.providers.engines.openai is enabled but OPENAI_API_KEY is not set");
            }
            OpenAIClient client = OpenAIOkHttpClient.builder()
                    .apiKey(p.apiKey())
                    .timeout(p.timeout())
                    .maxRetries(0) // the scan queue owns retries (REQ-10)
                    .build();
            return new OpenAiAdapter(client, p.model());
        }

        /** Gemini engine (scan-engine T8); registered only when enabled, and then a key is mandatory. */
        @Bean
        @ConditionalOnProperty(prefix = "geomaster.providers.engines.gemini", name = "enabled", havingValue = "true")
        Client geminiClient(ProvidersProperties props) {
            ProvidersProperties.EngineProperties p = props.engine(Engine.GEMINI);
            if (!p.hasApiKey()) {
                throw new IllegalStateException("geomaster.providers.engines.gemini is enabled but GEMINI_API_KEY is not set");
            }
            return Client.builder()
                    .apiKey(p.apiKey())
                    .vertexAI(false) // Gemini Developer API, not Vertex AI
                    .httpOptions(HttpOptions.builder()
                            .timeout(Math.toIntExact(p.timeout().toMillis()))
                            // one attempt: the scan queue owns retries (REQ-10)
                            .retryOptions(HttpRetryOptions.builder().attempts(1))
                            .build())
                    .build();
        }

        @Bean
        @ConditionalOnProperty(prefix = "geomaster.providers.engines.gemini", name = "enabled", havingValue = "true")
        GeminiAdapter geminiAdapter(Client geminiClient, ProvidersProperties props) {
            return new GeminiAdapter(geminiClient, props.engine(Engine.GEMINI).model(),
                    RedirectResolver.http(Duration.ofSeconds(5)));
        }
    
        /** Claude engine (scan-engine T9); registered only when enabled, and then a key is mandatory. */
        @Bean
        @ConditionalOnProperty(prefix = "geomaster.providers.engines.claude", name = "enabled", havingValue = "true")
        ClaudeAdapter claudeAdapter(ProvidersProperties props) {
            ProvidersProperties.EngineProperties p = props.engine(Engine.CLAUDE);
            if (!p.hasApiKey()) {
                throw new IllegalStateException("geomaster.providers.engines.claude is enabled but ANTHROPIC_API_KEY is not set");
            }
            return new ClaudeAdapter(AnthropicClients.create(p.apiKey(), p.timeout()), p.model());
        }
    }
}
