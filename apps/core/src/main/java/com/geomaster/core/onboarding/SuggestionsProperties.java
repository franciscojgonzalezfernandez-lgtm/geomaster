package com.geomaster.core.onboarding;

import com.geomaster.core.providers.ProvidersProperties;
import com.geomaster.core.providers.claude.ClaudeAdapter;
import org.springframework.boot.context.properties.ConfigurationProperties;

import java.time.Duration;
import java.util.Set;

/**
 * The prompt-suggestion model and its parameters (onboarding-agent REQ-2, REQ-8, NFR-12). The key is
 * the shared {@code ANTHROPIC_API_KEY}. {@code maxPerLanguage} bounds one call's size (latency and
 * cost) for plans without a prompt limit; it is not a plan limit, which always comes from
 * {@code plans.json}.
 */
@ConfigurationProperties("geomaster.suggestions")
public record SuggestionsProperties(
        Boolean enabled,
        String model,
        String apiKey,
        String effort,
        String thinking,
        Integer maxTokens,
        Duration timeout,
        Integer maxPerLanguage,
        Duration siteTimeout,
        ProvidersProperties.Prices prices) {

    static final Set<String> EFFORTS = Set.of("low", "medium", "high", "xhigh", "max");
    static final Set<String> THINKING = Set.of("disabled", "adaptive");

    public SuggestionsProperties {
        enabled = SuggestionsEnabledCondition.enabled(enabled == null ? null : enabled.toString(), apiKey);
        model = model == null ? "claude-sonnet-5-5" : model;
        effort = effort == null ? "low" : effort;
        thinking = thinking == null ? "adaptive" : thinking;
        if ("disabled".equals(thinking) && ClaudeAdapter.rejectsDisabledThinking(model)) {
            throw new IllegalArgumentException("geomaster.suggestions.thinking=disabled is rejected by " + model);
        }
        maxTokens = maxTokens == null ? 6000 : maxTokens;
        timeout = timeout == null ? Duration.ofSeconds(90) : timeout;
        maxPerLanguage = maxPerLanguage == null ? 30 : maxPerLanguage;
        siteTimeout = siteTimeout == null ? Duration.ofSeconds(6) : siteTimeout;
        if (!EFFORTS.contains(effort) || !THINKING.contains(thinking) || maxTokens <= 0 || maxPerLanguage <= 0) {
            throw new IllegalArgumentException("geomaster.suggestions effort/thinking/max-tokens/max-per-language out of range");
        }
        if (enabled && prices == null) {
            throw new IllegalArgumentException("enabled prompt suggestions need prices");
        }
    }

    public boolean hasApiKey() {
        return apiKey != null && !apiKey.isBlank();
    }

    @Override
    public String toString() { // never print the key
        return "SuggestionsProperties[enabled=" + enabled + ", model=" + model + ", apiKey=" + (hasApiKey() ? "***" : "")
                + ", effort=" + effort + ", thinking=" + thinking + ", maxTokens=" + maxTokens + ", timeout=" + timeout
                + ", maxPerLanguage=" + maxPerLanguage + ", siteTimeout=" + siteTimeout + ", prices=" + prices + "]";
    }
}
