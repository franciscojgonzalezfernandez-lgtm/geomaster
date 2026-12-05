package com.geomaster.core.recommendations;

import com.geomaster.core.providers.ProvidersProperties;
import com.geomaster.core.providers.claude.ClaudeAdapter;
import org.springframework.boot.context.properties.ConfigurationProperties;

import java.time.Duration;
import java.util.Set;

/**
 * The recommendation agent (recommendations REQ-6, REQ-10, REQ-25, NFR-12). The key is the shared
 * {@code ANTHROPIC_API_KEY}. {@code maxWritten} bounds one call (cost and latency); the rest keep
 * template text.
 */
@ConfigurationProperties("geomaster.recommendations.writer")
public record RecommendationWriterProperties(
        boolean enabled,
        String model,
        String apiKey,
        String effort,
        String thinking,
        Integer maxTokens,
        Duration timeout,
        Integer maxWritten,
        ProvidersProperties.Prices prices) {

    static final Set<String> EFFORTS = Set.of("low", "medium", "high", "xhigh", "max");
    static final Set<String> THINKING = Set.of("disabled", "adaptive");

    public RecommendationWriterProperties {
        model = model == null ? "claude-sonnet-5-5" : model;
        effort = effort == null ? "low" : effort;
        thinking = thinking == null ? "adaptive" : thinking;
        if ("disabled".equals(thinking) && ClaudeAdapter.rejectsDisabledThinking(model)) {
            throw new IllegalArgumentException("geomaster.recommendations.writer.thinking=disabled is rejected by " + model);
        }
        maxTokens = maxTokens == null ? 8000 : maxTokens;
        timeout = timeout == null ? Duration.ofSeconds(120) : timeout;
        maxWritten = maxWritten == null ? 8 : maxWritten;
        if (!EFFORTS.contains(effort) || !THINKING.contains(thinking) || maxTokens <= 0 || maxWritten <= 0) {
            throw new IllegalArgumentException("geomaster.recommendations.writer effort/thinking/max-tokens/max-written out of range");
        }
        if (enabled && prices == null) {
            throw new IllegalArgumentException("an enabled recommendation writer needs prices");
        }
    }

    public boolean hasApiKey() {
        return apiKey != null && !apiKey.isBlank();
    }

    @Override
    public String toString() { // never print the key
        return "RecommendationWriterProperties[enabled=" + enabled + ", model=" + model + ", apiKey="
                + (hasApiKey() ? "***" : "") + ", effort=" + effort + ", thinking=" + thinking + ", maxTokens="
                + maxTokens + ", timeout=" + timeout + ", maxWritten=" + maxWritten + ", prices=" + prices + "]";
    }
}
