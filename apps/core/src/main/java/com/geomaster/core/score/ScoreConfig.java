package com.geomaster.core.score;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** GEO Score wiring (geo-score). The calculator is pure; the snapshot job (T3) builds on this bean. */
@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(ScoreProperties.class)
public class ScoreConfig {

    @Bean
    ScoreCalculator scoreCalculator(ScoreProperties props) {
        return new ScoreCalculator(props.toWeights(), props.bootstrapResamples());
    }
}
