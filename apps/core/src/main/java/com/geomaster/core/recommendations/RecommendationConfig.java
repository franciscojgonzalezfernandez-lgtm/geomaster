package com.geomaster.core.recommendations;

import com.geomaster.core.score.ScoreCalculator;
import com.geomaster.core.score.WindowLoader;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/** Recommendations wiring (recommendations design): the job the extraction poller runs after scores. */
@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(RecommendationProperties.class)
public class RecommendationConfig {

    @Bean
    RecommendationJob recommendationJob(RecommendationRepository repo, RecommendationFactsRepository facts,
                                        WindowLoader windows, RecommendationProperties props,
                                        ScoreCalculator calculator, PlatformTransactionManager txManager) {
        return new RecommendationJob(repo, facts, windows, props, calculator.weights(),
                new TransactionTemplate(txManager));
    }
}
