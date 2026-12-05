package com.geomaster.core.recommendations;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * {@code geomaster.recommendations.*} (recommendations design). Thresholds are rule calibration, not
 * plan limits; plan caps come from {@code plans.json} (REQ-18).
 *
 * @param enabled        generate recommendations after each analysed scan
 * @param maxCandidates  candidates kept after ranking
 * @param excerptChars   characters of an evidence excerpt around the relevant mention
 * @param maxAttempts    attempts before a run stays {@code failed} (REQ-24)
 */
@ConfigurationProperties("geomaster.recommendations")
public record RecommendationProperties(Boolean enabled, Integer maxCandidates, Integer excerptChars,
                                       Integer maxAttempts) {

    public RecommendationProperties {
        enabled = enabled == null || enabled;
        maxCandidates = maxCandidates == null ? Thresholds.defaults().maxCandidates() : maxCandidates;
        excerptChars = excerptChars == null ? 400 : excerptChars;
        maxAttempts = maxAttempts == null ? 3 : maxAttempts;
        if (maxCandidates < 1 || excerptChars < 80 || maxAttempts < 1) {
            throw new IllegalArgumentException("geomaster.recommendations: max-candidates >= 1, excerpt-chars >= 80, max-attempts >= 1");
        }
    }

    public Thresholds thresholds() {
        Thresholds d = Thresholds.defaults();
        return new Thresholds(d.minWindow(), d.minGroup(), d.citedSources(), d.gapShare(), d.lowPresence(),
                d.positiveShare(), d.amplifyCeiling(), d.prominenceFloor(), d.prominencePosition(), d.engineGap(),
                d.quoteShare(), d.emergingShare(), maxCandidates);
    }
}
