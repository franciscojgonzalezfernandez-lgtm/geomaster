package com.geomaster.core.score;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.SplittableRandom;
import java.util.TreeMap;
import java.util.UUID;

/**
 * GEO Score over one window of answers (geo-score REQ-2..REQ-7, PRD "Metodología de medición").
 * Pure: no Spring, no database, deterministic for a given seed.
 *
 * <ul>
 *   <li>P, V, A, per-engine presence and per-brand share: Wilson 95 % intervals.</li>
 *   <li>R and the composite: percentile bootstrap, resampling whole clusters of answers to the same
 *       prompt and language (all engines, samples and scans), because those answers are correlated.</li>
 *   <li>An axis with a zero denominator counts as 0 in the composite and is insufficient itself.</li>
 *   <li>Without a technical result T is {@code pending} and the other weights are rescaled.</li>
 * </ul>
 */
public final class ScoreCalculator {

    public static final int DEFAULT_RESAMPLES = 2_000;

    private final Weights weights;
    private final int resamples;

    public ScoreCalculator(Weights weights, int resamples) {
        this.weights = Objects.requireNonNull(weights);
        if (resamples < 1) {
            throw new IllegalArgumentException("resamples must be >= 1");
        }
        this.resamples = resamples;
    }

    public Weights weights() {
        return weights;
    }

    /**
     * @param facts        the window's answers with data, already filtered
     * @param ownBrandId   the project's own brand (reported first in {@code brands})
     * @param competitors  tracked competitors to report, in display order, also when never mentioned
     * @param technical    technical diagnosis 0–100, or null while {@code web-audit} has no result
     * @param seed         bootstrap seed, see {@link ScoreSeed}
     */
    public ScoreResult calculate(List<AnswerFact> facts, UUID ownBrandId, List<UUID> competitors,
                                 Double technical, long seed) {
        Objects.requireNonNull(facts, "facts");
        if (technical != null && (technical < 0 || technical > 100)) {
            throw new IllegalArgumentException("technical must be 0-100");
        }
        boolean hasT = technical != null;
        double t = hasT ? technical : 0;

        Totals all = new Totals();
        Map<ClusterKey, Totals> byCluster = new LinkedHashMap<>();
        for (AnswerFact f : facts) {
            all.add(f);
            byCluster.computeIfAbsent(new ClusterKey(f.promptId(), f.locale()), k -> new Totals()).add(f);
        }
        Totals[] clusters = byCluster.values().toArray(Totals[]::new);
        Bootstrap boot = bootstrap(clusters, hasT, t, seed);

        Estimate score;
        if (all.answers == 0) {
            score = Estimate.empty();
        } else {
            double value = composite(all, hasT, t);
            // Percentile bounds can miss a skewed point estimate; keep the estimate inside its interval.
            score = Estimate.of(value, Math.min(value, boot.compositeLow), Math.max(value, boot.compositeHigh), all.answers);
        }

        Estimate prominence = all.hits == 0 ? Estimate.empty()
                : Estimate.of(100 * all.prominence / all.hits,
                        Math.min(100 * all.prominence / all.hits, boot.prominenceLow),
                        Math.max(100 * all.prominence / all.hits, boot.prominenceHigh), all.hits);

        List<ScoreResult.AxisResult> axes = List.of(
                axis(Axis.PRESENCE, hasT, Wilson.estimate(all.hits, all.answers)),
                axis(Axis.PROMINENCE, hasT, prominence),
                axis(Axis.SHARE_OF_VOICE, hasT, Wilson.estimate(all.hits, all.hits + all.competitorMentions)),
                axis(Axis.AUTHORITY, hasT, Wilson.estimate(all.ownCited, all.cited)),
                hasT
                        ? new ScoreResult.AxisResult(Axis.TECHNICAL, weights.effective(Axis.TECHNICAL, true),
                                ScoreResult.Status.OK, new Estimate(t, t, t, 0, true)) // not sampled: no interval
                        : new ScoreResult.AxisResult(Axis.TECHNICAL, 0, ScoreResult.Status.PENDING, Estimate.empty()));

        return new ScoreResult(weights.versionFor(hasT), all.answers, score, axes, engines(facts),
                brands(facts, all, ownBrandId, competitors), all.untracked, seed);
    }

    private ScoreResult.AxisResult axis(Axis axis, boolean hasT, Estimate e) {
        ScoreResult.Status status = e.sufficient() ? ScoreResult.Status.OK : ScoreResult.Status.INSUFFICIENT;
        return new ScoreResult.AxisResult(axis, weights.effective(axis, hasT), status, e);
    }

    /** Weighted sum in percent; an axis with a zero denominator contributes 0 (decision 2, REQ-6). */
    private double composite(Totals s, boolean hasT, double technical) {
        double p = (double) s.hits / s.answers;
        double r = s.hits == 0 ? 0 : s.prominence / s.hits;
        int voice = s.hits + s.competitorMentions;
        double v = voice == 0 ? 0 : (double) s.hits / voice;
        double a = s.cited == 0 ? 0 : (double) s.ownCited / s.cited;
        return 100 * (weights.effective(Axis.PRESENCE, hasT) * p
                + weights.effective(Axis.PROMINENCE, hasT) * r
                + weights.effective(Axis.SHARE_OF_VOICE, hasT) * v
                + weights.effective(Axis.AUTHORITY, hasT) * a)
                + weights.effective(Axis.TECHNICAL, hasT) * technical;
    }

    private Bootstrap bootstrap(Totals[] clusters, boolean hasT, double technical, long seed) {
        if (clusters.length == 0) {
            return new Bootstrap(Double.NaN, Double.NaN, Double.NaN, Double.NaN);
        }
        SplittableRandom random = new SplittableRandom(seed);
        double[] composites = new double[resamples];
        double[] prominences = new double[resamples];
        int validProminences = 0;
        Totals sample = new Totals();
        for (int b = 0; b < resamples; b++) {
            sample.clear();
            for (int i = 0; i < clusters.length; i++) {
                sample.add(clusters[random.nextInt(clusters.length)]);
            }
            composites[b] = composite(sample, hasT, technical);
            if (sample.hits > 0) {
                prominences[validProminences++] = 100 * sample.prominence / sample.hits;
            }
        }
        Arrays.sort(composites);
        double[] r = Arrays.copyOf(prominences, validProminences);
        Arrays.sort(r);
        return new Bootstrap(quantile(composites, 0.025), quantile(composites, 0.975),
                r.length == 0 ? Double.NaN : quantile(r, 0.025), r.length == 0 ? Double.NaN : quantile(r, 0.975));
    }

    /** Linear interpolation between order statistics (Hyndman–Fan type 7) on a sorted array. */
    static double quantile(double[] sorted, double q) {
        double h = (sorted.length - 1) * q;
        int lo = (int) Math.floor(h);
        int hi = Math.min(lo + 1, sorted.length - 1);
        return sorted[lo] + (h - lo) * (sorted[hi] - sorted[lo]);
    }

    private static List<ScoreResult.EngineResult> engines(List<AnswerFact> facts) {
        Map<String, int[]> counts = new TreeMap<>();
        for (AnswerFact f : facts) {
            int[] c = counts.computeIfAbsent(f.engine(), e -> new int[2]);
            c[0]++;
            if (f.ownMentioned()) {
                c[1]++;
            }
        }
        List<ScoreResult.EngineResult> out = new ArrayList<>();
        counts.forEach((engine, c) -> out.add(new ScoreResult.EngineResult(engine, c[0], c[1], Wilson.estimate(c[1], c[0]))));
        return out;
    }

    private static List<ScoreResult.BrandShare> brands(List<AnswerFact> facts, Totals all, UUID ownBrandId,
                                                       List<UUID> competitors) {
        Map<UUID, Integer> mentions = new HashMap<>();
        for (AnswerFact f : facts) {
            for (UUID id : f.competitorsMentioned()) {
                mentions.merge(id, 1, Integer::sum);
            }
        }
        int voice = all.hits + all.competitorMentions;
        List<ScoreResult.BrandShare> out = new ArrayList<>();
        out.add(new ScoreResult.BrandShare(ownBrandId, true, all.hits, Wilson.estimate(all.hits, voice)));
        for (UUID id : competitors == null ? List.<UUID>of() : competitors) {
            int m = mentions.getOrDefault(id, 0);
            out.add(new ScoreResult.BrandShare(id, false, m, Wilson.estimate(m, voice)));
        }
        return out;
    }

    private record ClusterKey(UUID promptId, String locale) {
    }

    private record Bootstrap(double compositeLow, double compositeHigh, double prominenceLow, double prominenceHigh) {
    }

    /** Sufficient statistics of a set of answers; additive, so a cluster resample is a sum. */
    private static final class Totals {
        int answers;
        int hits;
        double prominence;
        int competitorMentions;
        int cited;
        int ownCited;
        int untracked;

        void add(AnswerFact f) {
            answers++;
            if (f.ownMentioned()) {
                hits++;
                prominence += f.prominence();
            }
            competitorMentions += f.competitorsMentioned().size();
            if (f.hasCitations()) {
                cited++;
            }
            if (f.ownCited()) {
                ownCited++;
            }
            untracked += f.untrackedMentions();
        }

        void add(Totals o) {
            answers += o.answers;
            hits += o.hits;
            prominence += o.prominence;
            competitorMentions += o.competitorMentions;
            cited += o.cited;
            ownCited += o.ownCited;
            untracked += o.untracked;
        }

        void clear() {
            answers = hits = competitorMentions = cited = ownCited = untracked = 0;
            prominence = 0;
        }
    }
}
