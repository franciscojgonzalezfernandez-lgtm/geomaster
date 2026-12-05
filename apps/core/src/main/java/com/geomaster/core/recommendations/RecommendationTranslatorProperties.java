package com.geomaster.core.recommendations;

import com.geomaster.core.providers.ProvidersProperties;
import org.springframework.boot.context.properties.ConfigurationProperties;

import java.time.Duration;

/**
 * The translation of stored recommendation text into another interface language (recommendations
 * REQ-9, REQ-10): a cheap model, one call per recommendation and language, cached in the row. The key
 * is the shared {@code ANTHROPIC_API_KEY}. {@code async=false} runs translations on the caller's thread
 * (tests).
 */
@ConfigurationProperties("geomaster.recommendations.translator")
public record RecommendationTranslatorProperties(
        boolean enabled,
        String model,
        String apiKey,
        Integer maxTokens,
        Duration timeout,
        Boolean async,
        ProvidersProperties.Prices prices) {

    public RecommendationTranslatorProperties {
        model = model == null ? "claude-haiku-5-5" : model;
        maxTokens = maxTokens == null ? 2000 : maxTokens;
        timeout = timeout == null ? Duration.ofSeconds(60) : timeout;
        async = async == null || async;
        if (maxTokens <= 0) {
            throw new IllegalArgumentException("geomaster.recommendations.translator.max-tokens must be positive");
        }
        if (enabled && prices == null) {
            throw new IllegalArgumentException("an enabled recommendation translator needs prices");
        }
    }

    public boolean hasApiKey() {
        return apiKey != null && !apiKey.isBlank();
    }

    @Override
    public String toString() { // never print the key
        return "RecommendationTranslatorProperties[enabled=" + enabled + ", model=" + model + ", apiKey="
                + (hasApiKey() ? "***" : "") + ", maxTokens=" + maxTokens + ", timeout=" + timeout + ", async="
                + async + ", prices=" + prices + "]";
    }
}
