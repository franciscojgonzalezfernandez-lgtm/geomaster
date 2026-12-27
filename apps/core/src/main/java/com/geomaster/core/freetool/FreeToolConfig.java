package com.geomaster.core.freetool;

import com.geomaster.core.budget.BudgetGuard;
import com.geomaster.core.providers.CostCalculator;
import com.geomaster.core.providers.claude.AnthropicClients;
import com.geomaster.core.providers.claude.ClaudeAdapter;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Clock;

@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties({FreeToolProperties.class, FreeQuestionProperties.class})
public class FreeToolConfig {

    @Bean
    FreeCheckRepository freeCheckRepository(JdbcClient db) {
        return new FreeCheckRepository(db);
    }

    @Bean
    FreeChecks freeChecks(FreeCheckRepository checks, FreeToolProperties props, BudgetGuard budget, PlatformTransactionManager tx) {
        return new FreeChecks(checks, props, budget, new TransactionTemplate(tx), Clock.systemUTC());
    }

    /** Only where the free tool is on ({@code FREE_TOOL_ENABLED}, default off; REQ-13). */
    @Bean
    @ConditionalOnProperty("geomaster.free-tool.question.enabled")
    FreeQuestionWriter freeQuestionWriter(FreeQuestionProperties props, CostCalculator costs) {
        if (!props.hasApiKey()) {
            throw new IllegalStateException("the free tool is enabled but ANTHROPIC_API_KEY is not set");
        }
        return new FreeQuestionWriter(new ClaudeAdapter(AnthropicClients.create(props.apiKey(), props.timeout())), props, costs);
    }
}
