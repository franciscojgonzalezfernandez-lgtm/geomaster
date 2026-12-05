package com.geomaster.core.onboarding;

import org.springframework.context.annotation.Condition;
import org.springframework.context.annotation.ConditionContext;
import org.springframework.core.env.Environment;
import org.springframework.core.type.AnnotatedTypeMetadata;

/**
 * Prompt suggestions are on by default whenever the shared Anthropic key is set; an explicit
 * {@code geomaster.suggestions.enabled} ({@code SUGGESTIONS_ENABLED}) of {@code true} or {@code false}
 * wins. With {@code true} and no key, the bean factory fails fast (onboarding-agent REQ-8, REQ-11).
 */
public class SuggestionsEnabledCondition implements Condition {

    @Override
    public boolean matches(ConditionContext context, AnnotatedTypeMetadata metadata) {
        Environment env = context.getEnvironment();
        return enabled(env.getProperty("geomaster.suggestions.enabled"), env.getProperty("geomaster.suggestions.api-key"));
    }

    static boolean enabled(String flag, String apiKey) {
        if (flag != null && !flag.isBlank()) {
            return Boolean.parseBoolean(flag.trim());
        }
        return apiKey != null && !apiKey.isBlank();
    }
}
