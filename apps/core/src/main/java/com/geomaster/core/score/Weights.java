package com.geomaster.core.score;

import java.util.Locale;

/**
 * GEO Score weights and the formula version they belong to (PRD: 0.35 P + 0.20 R + 0.20 V + 0.15 A +
 * 0.10 T = {@code geo-1}). {@code WeightsTest} pins version → {@link #canonical()}, so changing a weight
 * without bumping the version fails the build (NFR-13).
 */
public record Weights(String formulaVersion, double presence, double prominence, double shareOfVoice,
                      double authority, double technical) {

    /** Suffix of the formula version used while the project has no technical diagnosis (REQ-5). */
    public static final String NO_TECHNICAL_SUFFIX = "-noT";

    public Weights {
        if (formulaVersion == null || !formulaVersion.matches("geo-[0-9]+")) {
            throw new IllegalArgumentException("formula version must look like geo-<n>");
        }
        double sum = presence + prominence + shareOfVoice + authority + technical;
        if (presence < 0 || prominence < 0 || shareOfVoice < 0 || authority < 0 || technical < 0
                || Math.abs(sum - 1) > 1e-9 || technical >= 1) {
            throw new IllegalArgumentException("weights must be >= 0, sum to 1 and leave room for P, R, V, A");
        }
    }

    public double of(Axis axis) {
        return switch (axis) {
            case PRESENCE -> presence;
            case PROMINENCE -> prominence;
            case SHARE_OF_VOICE -> shareOfVoice;
            case AUTHORITY -> authority;
            case TECHNICAL -> technical;
        };
    }

    /**
     * The weight actually applied: without a technical result, T gets 0 and the other four are
     * rescaled to sum to 1 (decision 1, REQ-5).
     */
    public double effective(Axis axis, boolean hasTechnical) {
        if (hasTechnical) {
            return of(axis);
        }
        return axis == Axis.TECHNICAL ? 0 : of(axis) / (1 - technical);
    }

    public String versionFor(boolean hasTechnical) {
        return hasTechnical ? formulaVersion : formulaVersion + NO_TECHNICAL_SUFFIX;
    }

    /** Stable text of the weights, pinned per formula version. */
    public String canonical() {
        return String.format(Locale.ROOT, "P=%.4f R=%.4f V=%.4f A=%.4f T=%.4f",
                presence, prominence, shareOfVoice, authority, technical);
    }
}
