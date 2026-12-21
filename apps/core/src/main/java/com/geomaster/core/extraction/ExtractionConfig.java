package com.geomaster.core.extraction;

import com.geomaster.core.jobs.JobsProperties;
import com.geomaster.core.jobs.WorkSignal;
import com.geomaster.core.observability.ScanTelemetry;
import com.geomaster.core.providers.CostCalculator;
import com.geomaster.core.providers.claude.AnthropicClients;
import com.geomaster.core.providers.claude.ClaudeAdapter;
import com.geomaster.core.scan.ScanWorkerProperties;
import com.geomaster.core.recommendations.RecommendationJob;
import com.geomaster.core.score.ScoreSnapshotJob;
import com.geomaster.core.score.ScoreSnapshotRepository;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Clock;

/** The extractor, wired only when {@code geomaster.extractor.enabled=true}; then a key is mandatory (fail fast). */
@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(ExtractorProperties.class)
public class ExtractionConfig {

    @Bean
    @ConditionalOnProperty(prefix = "geomaster.extractor", name = "enabled", havingValue = "true")
    Extractor extractor(ExtractorProperties props, CostCalculator costs) {
        if (!props.hasApiKey()) {
            throw new IllegalStateException("geomaster.extractor is enabled but ANTHROPIC_API_KEY is not set");
        }
        ClaudeAdapter claude = new ClaudeAdapter(AnthropicClients.create(props.apiKey(), props.timeout()));
        return new Extractor(claude, props, ExtractorPrompt.current(), costs);
    }

    /** Always registered; idle without an {@link Extractor} (disabled, or no test extractor). */
    @Bean
    ExtractionWorker extractionWorker(ExtractionQueueRepository queue, ObjectProvider<Extractor> extractor,
                                      ExtractorProperties props, ScanWorkerProperties worker, ScanTelemetry telemetry,
                                      ScanAnalyser analyser, ScoreSnapshotJob scores,
                                      RecommendationJob recommendations, WorkSignal signal, JobsProperties jobs) {
        return new ExtractionWorker(queue, extractor.getIfAvailable(), props.concurrency(), worker, telemetry,
                analyser, scores, recommendations, Clock.systemUTC(), signal, jobs);
    }

    @Bean
    ScanAnalyser scanAnalyser(AnalysisRepository repo, ScoreSnapshotRepository snapshots,
                              PlatformTransactionManager txManager) {
        return new ScanAnalyser(repo, snapshots, new TransactionTemplate(txManager));
    }
}
