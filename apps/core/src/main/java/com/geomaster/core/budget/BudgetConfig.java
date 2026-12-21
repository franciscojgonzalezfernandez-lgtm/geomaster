package com.geomaster.core.budget;

import com.geomaster.core.plans.Plans;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.simple.JdbcClient;

import java.time.Clock;

@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(BudgetProperties.class)
public class BudgetConfig {

    @Bean
    SpendRepository spendRepository(JdbcClient db, Plans plans) {
        return new SpendRepository(db, plans);
    }

    @Bean
    OpsCostsRepository opsCostsRepository(JdbcClient db) {
        return new OpsCostsRepository(db);
    }

    @Bean
    OpsCostsService opsCostsService(OpsCostsRepository costs, SpendRepository spend, BudgetProperties properties) {
        return new OpsCostsService(costs, spend, properties, Clock.systemUTC());
    }

    /** {@link ForecastBudgetGuard} unless disabled (REQ-10); tests may supply their own guard. */
    @Bean
    @ConditionalOnMissingBean(BudgetGuard.class)
    BudgetGuard budgetGuard(BudgetProperties properties, SpendRepository spend) {
        return properties.enabled()
                ? new ForecastBudgetGuard(spend, properties, Clock.systemUTC())
                : new AllowAllBudgetGuard();
    }
}
