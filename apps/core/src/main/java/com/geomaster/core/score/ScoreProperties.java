package com.geomaster.core.score;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * GEO Score formula from config (geo-score design, NFR-12). Bump {@code formula-version} whenever a
 * weight changes; {@code WeightsTest} pins the pair.
 *
 * <pre>
 * geomaster.score.formula-version=geo-1
 * geomaster.score.weights.presence=0.35
 * </pre>
 */
@ConfigurationProperties("geomaster.score")
public record ScoreProperties(String formulaVersion, WeightValues weights, Integer bootstrapResamples) {

    public record WeightValues(double presence, double prominence, double shareOfVoice, double authority,
                               double technical) {
    }

    public ScoreProperties {
        formulaVersion = formulaVersion == null ? "geo-1" : formulaVersion;
        weights = weights == null ? new WeightValues(0.35, 0.20, 0.20, 0.15, 0.10) : weights;
        bootstrapResamples = bootstrapResamples == null ? ScoreCalculator.DEFAULT_RESAMPLES : bootstrapResamples;
        if (bootstrapResamples < 200) {
            throw new IllegalArgumentException("geomaster.score.bootstrap-resamples must be >= 200");
        }
        weightsOf(formulaVersion, weights); // validate at startup
    }

    public Weights toWeights() {
        return weightsOf(formulaVersion, weights);
    }

    private static Weights weightsOf(String version, WeightValues w) {
        return new Weights(version, w.presence(), w.prominence(), w.shareOfVoice(), w.authority(), w.technical());
    }
}
