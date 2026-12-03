package com.geomaster.core.onboarding;

import com.geomaster.core.providers.CostCalculator;
import com.geomaster.core.providers.claude.AnthropicClients;
import com.geomaster.core.providers.claude.ClaudeAdapter;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * The prompt suggester, wired only when {@code geomaster.suggestions.enabled=true}; then a key is
 * mandatory (fail fast). Without it the endpoint answers 503 (onboarding-agent REQ-11).
 */
@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(SuggestionsProperties.class)
public class SuggestionsConfig {

    @Bean
    @ConditionalOnProperty(prefix = "geomaster.suggestions", name = "enabled", havingValue = "true")
    PromptSuggester promptSuggester(SuggestionsProperties props, CostCalculator costs) {
        if (!props.hasApiKey()) {
            throw new IllegalStateException("geomaster.suggestions is enabled but ANTHROPIC_API_KEY is not set");
        }
        return new PromptSuggester(new ClaudeAdapter(AnthropicClients.create(props.apiKey(), props.timeout())), props, costs);
    }

    @Bean
    SiteReader siteReader(SuggestionsProperties props) {
        return SiteReader.http(props.siteTimeout());
    }
}
