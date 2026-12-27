package com.geomaster.core.freetool;

import com.geomaster.core.providers.ProvidersProperties;
import org.springframework.boot.context.properties.ConfigurationProperties;

import java.time.Duration;

/**
 * The model that writes the free tool's question (free-tool REQ-5, NFR-12): a cheap one, as the visitor
 * is anonymous and waiting. The key is the shared {@code ANTHROPIC_API_KEY}; {@code enabled} follows
 * {@code FREE_TOOL_ENABLED}.
 */
@ConfigurationProperties("geomaster.free-tool.question")
public record FreeQuestionProperties(boolean enabled, String model, String apiKey, Integer maxTokens, Duration timeout,
                                     ProvidersProperties.Prices prices) {

    public FreeQuestionProperties {
        model = model == null ? "claude-haiku-5-5" : model;
        maxTokens = maxTokens == null ? 1000 : maxTokens;
        timeout = timeout == null ? Duration.ofSeconds(15) : timeout;
        if (maxTokens <= 0) {
            throw new IllegalArgumentException("geomaster.free-tool.question.max-tokens must be positive");
        }
        if (enabled && prices == null) {
            throw new IllegalArgumentException("the enabled free tool needs geomaster.free-tool.question.prices");
        }
    }

    public boolean hasApiKey() {
        return apiKey != null && !apiKey.isBlank();
    }

    @Override
    public String toString() { // never print the key
        return "FreeQuestionProperties[enabled=" + enabled + ", model=" + model + ", apiKey=" + (hasApiKey() ? "***" : "")
                + ", maxTokens=" + maxTokens + ", timeout=" + timeout + ", prices=" + prices + "]";
    }
}
