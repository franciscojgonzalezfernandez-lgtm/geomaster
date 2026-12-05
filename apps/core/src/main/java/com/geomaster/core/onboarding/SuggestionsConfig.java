package com.geomaster.core.onboarding;

import com.geomaster.core.providers.CostCalculator;
import com.geomaster.core.providers.claude.AnthropicClients;
import com.geomaster.core.providers.claude.ClaudeAdapter;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Conditional;
import org.springframework.context.annotation.Configuration;

/**
 * The prompt suggester, wired when the Anthropic key is set unless {@code geomaster.suggestions.enabled=false}
 * (see {@link SuggestionsEnabledCondition}); an explicit {@code true} without a key fails fast. Without
 * the bean the endpoint answers 503 (onboarding-agent REQ-11).
 */
@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(SuggestionsProperties.class)
public class SuggestionsConfig {

    @Bean
    @Conditional(SuggestionsEnabledCondition.class)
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
