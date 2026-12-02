package com.geomaster.core.score;

import com.geomaster.core.observability.ScanTelemetry;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/** GEO Score wiring (geo-score): the pure calculator and the snapshot job the extraction poller runs. */
@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(ScoreProperties.class)
public class ScoreConfig {

    @Bean
    ScoreCalculator scoreCalculator(ScoreProperties props) {
        return new ScoreCalculator(props.toWeights(), props.bootstrapResamples());
    }

    @Bean
    ScoreSnapshotJob scoreSnapshotJob(ScoreSnapshotRepository snapshots, WindowLoader windows, AnswerFactRepository facts,
                                      ScoreCalculator calculator, ScanTelemetry telemetry, PlatformTransactionManager txManager) {
        return new ScoreSnapshotJob(snapshots, windows, facts, calculator, telemetry, new TransactionTemplate(txManager));
    }
}
