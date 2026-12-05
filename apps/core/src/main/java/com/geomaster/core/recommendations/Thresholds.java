package com.geomaster.core.recommendations;

/**
 * Candidate rule thresholds (recommendations design, "Candidate rules"). Calibrated during the beta,
 * not plan limits; {@link #defaults()} holds the values the design starts from.
 *
 * @param minWindow        answers with data a window needs before any candidate (REQ-5)
 * @param minGroup         answers a language × topic/engine group needs before a rule reads it
 * @param citedSources     answers naming a competitor but not the own brand that must cite a third-party domain
 * @param gapShare         share of a group's own-absent answers a competitor must lead
 * @param lowPresence      presence below which FAQ / comparison content is suggested
 * @param positiveShare    share of positive own mentions for {@code amplify_positive}
 * @param amplifyCeiling   presence below which positive mentions are worth amplifying
 * @param prominenceFloor  presence from which prominence is the gap
 * @param prominencePosition mean own position above which prominence is the gap
 * @param engineGap        presence points an engine must trail the best engine by
 * @param quoteShare       share of own-named answers citing the own domain below which a quote block helps
 * @param emergingShare    share of a language's answers an untracked brand must appear in
 * @param maxCandidates    candidates kept after ranking
 */
public record Thresholds(int minWindow, int minGroup, int citedSources, double gapShare, double lowPresence,
                         double positiveShare, double amplifyCeiling, double prominenceFloor,
                         double prominencePosition, double engineGap, double quoteShare, double emergingShare,
                         int maxCandidates) {

    public static Thresholds defaults() {
        return new Thresholds(30, 5, 3, 0.30, 0.25, 0.60, 0.60, 0.30, 2.0, 0.20, 0.10, 0.15, 12);
    }
}
