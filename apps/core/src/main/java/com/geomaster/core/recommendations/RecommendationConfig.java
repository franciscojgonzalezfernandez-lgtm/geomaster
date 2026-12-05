package com.geomaster.core.recommendations;

import com.geomaster.core.budget.BudgetGuard;
import com.geomaster.core.providers.CostCalculator;
import com.geomaster.core.providers.claude.AnthropicClients;
import com.geomaster.core.providers.claude.ClaudeAdapter;
import com.geomaster.core.score.ScoreCalculator;
import com.geomaster.core.score.WindowLoader;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Recommendations wiring (recommendations design): the job the extraction poller runs after scores,
 * and the agent writer, wired only when {@code geomaster.recommendations.writer.enabled=true} (then a
 * key is mandatory). Without the writer, recommendations keep template text (REQ-8). The translator
 * (REQ-9) is wired the same way; without it, text is served in the language it was written in.
 */
@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties({RecommendationProperties.class, RecommendationWriterProperties.class,
        RecommendationTranslatorProperties.class})
public class RecommendationConfig {

    @Bean
    @ConditionalOnProperty(prefix = "geomaster.recommendations.writer", name = "enabled", havingValue = "true")
    RecommendationWriter recommendationWriter(RecommendationWriterProperties props, CostCalculator costs) {
        if (!props.hasApiKey()) {
            throw new IllegalStateException("geomaster.recommendations.writer is enabled but ANTHROPIC_API_KEY is not set");
        }
        return new RecommendationWriter(new ClaudeAdapter(AnthropicClients.create(props.apiKey(), props.timeout())),
                props, costs);
    }

    @Bean
    @ConditionalOnProperty(prefix = "geomaster.recommendations.translator", name = "enabled", havingValue = "true")
    RecommendationTranslator recommendationTranslator(RecommendationTranslatorProperties props, CostCalculator costs) {
        if (!props.hasApiKey()) {
            throw new IllegalStateException("geomaster.recommendations.translator is enabled but ANTHROPIC_API_KEY is not set");
        }
        return new RecommendationTranslator(new ClaudeAdapter(AnthropicClients.create(props.apiKey(), props.timeout())),
                props, costs);
    }

    @Bean
    TranslationService recommendationTranslations(RecommendationRepository repo,
                                                  ObjectProvider<RecommendationTranslator> translator, BudgetGuard budget) {
        return new TranslationService(repo, translator.getIfAvailable(), budget);
    }

    @Bean
    RecommendationJob recommendationJob(RecommendationRepository repo, RecommendationFactsRepository facts,
                                        WindowLoader windows, RecommendationProperties props,
                                        ScoreCalculator calculator, PlatformTransactionManager txManager,
                                        ObjectProvider<RecommendationWriter> writer, BudgetGuard budget,
                                        AffectedPresence presence) {
        return new RecommendationJob(repo, facts, windows, props, calculator.weights(),
                new TransactionTemplate(txManager), writer.getIfAvailable(), budget, presence);
    }
}
