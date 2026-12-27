package com.geomaster.core.freetool;

import com.geomaster.core.budget.BudgetGuard;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Clock;

@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(FreeToolProperties.class)
public class FreeToolConfig {

    @Bean
    FreeCheckRepository freeCheckRepository(JdbcClient db) {
        return new FreeCheckRepository(db);
    }

    @Bean
    FreeChecks freeChecks(FreeCheckRepository checks, FreeToolProperties props, BudgetGuard budget, PlatformTransactionManager tx) {
        return new FreeChecks(checks, props, budget, new TransactionTemplate(tx), Clock.systemUTC());
    }
}
