package com.geomaster.core.recommendations;

import com.geomaster.core.recommendations.RecommendationType.Level;
import com.geomaster.core.score.Weights;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Impact, effort, confidence and priority for candidates (recommendations REQ-4): priority = range
 * midpoint × confidence factor; sorted, cut to {@code maxCandidates} and labelled p1/p2/p3 by thirds.
 */
public final class Ranker {

    private final Weights weights;
    private final int maxCandidates;

    public Ranker(Weights weights, int maxCandidates) {
        this.weights = weights;
        this.maxCandidates = maxCandidates;
    }

    /** A candidate with its numbers. */
    public record Ranked(Candidate candidate, PointRange.Range range, Level impact, Level effort,
                         Level confidence, double priority, String label) {

        public String key() {
            return candidate.key();
        }
    }

    public List<Ranked> rank(List<Candidate> candidates, boolean hasTechnical) {
        List<Ranked> scored = new ArrayList<>();
        for (Candidate c : candidates) {
            PointRange.Range range = PointRange.of(c, weights, hasTechnical);
            if (range == null) {
                continue;
            }
            Level confidence = confidence(c);
            scored.add(new Ranked(c, range, impact(range), c.type().effort(), confidence,
                    range.midpoint() * factor(confidence), null));
        }
        scored.sort(Comparator.comparingDouble(Ranked::priority).reversed().thenComparing(Ranked::key));
        List<Ranked> kept = scored.subList(0, Math.min(maxCandidates, scored.size()));
        int n = kept.size();
        List<Ranked> out = new ArrayList<>(n);
        for (int i = 0; i < n; i++) {
            Ranked r = kept.get(i);
            out.add(new Ranked(r.candidate(), r.range(), r.impact(), r.effort(), r.confidence(), r.priority(),
                    label(i, n)));
        }
        return out;
    }

    static Level impact(PointRange.Range range) {
        double mid = range.midpoint();
        return mid >= 3 ? Level.HIGH : mid >= 1 ? Level.MEDIUM : Level.LOW;
    }

    static Level confidence(Candidate c) {
        if (c.type() == RecommendationType.TECHNICAL) {
            return Level.HIGH; // a deterministic check of the site, not a sample of answers
        }
        int a = c.affected().size();
        if (a >= 30 && c.engines().size() >= 2) {
            return Level.HIGH;
        }
        return a >= 10 ? Level.MEDIUM : Level.LOW;
    }

    static double factor(Level confidence) {
        return switch (confidence) {
            case LOW -> 0.5;
            case MEDIUM -> 0.75;
            case HIGH -> 1.0;
        };
    }

    /** p1 for the top third (rounded up), p2 for the next, p3 for the rest. */
    static String label(int index, int n) {
        int third = (n + 2) / 3;
        return index < third ? "p1" : index < 2 * third ? "p2" : "p3";
    }
}
