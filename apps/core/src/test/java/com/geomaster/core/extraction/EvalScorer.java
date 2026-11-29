package com.geomaster.core.extraction;

import com.geomaster.core.brands.BrandNormalizer;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;
import java.util.regex.Pattern;

/**
 * Scores extractor output against the gold labels of the eval dataset (extraction-analysis REQ-21).
 * Pure and free, so the scoring rules have their own unit test ({@code EvalScorerTest}).
 *
 * <p>Matching happens <em>after resolution</em>, the way a project sees it: each gold brand becomes a
 * tracked brand whose name and variants are its aliases (domain-like variants become domain aliases),
 * the production {@link GroundingCheck} and {@link MentionResolver} run on the model output, and then:
 * <ul>
 *   <li>true positive: a gold brand that at least one predicted mention resolves to;</li>
 *   <li>false positive: a predicted mention that resolves to no gold brand (counted once per key);</li>
 *   <li>false negative: a gold brand no mention resolves to. A failed extraction makes all its gold
 *       brands false negatives.</li>
 * </ul>
 * Position accuracy compares ranks among the true positives only (gold order vs predicted order), so
 * one extra or missing brand does not shift every later position. Sentiment and recommended accuracy
 * are over true positives.
 *
 * <p>Citation-only brands are out of scope: a brand (gold or predicted) whose forms appear only inside
 * markdown citation links ({@code ([elpais.com](https://…))}) or bare URLs is a cited source, scored by
 * the citation classes (Authority axis), not a mention. Such gold brands count neither as hits nor as
 * misses, and such predictions are not false positives.
 */
final class EvalScorer {

    static final double MIN_PRECISION = 0.95;
    static final double MIN_RECALL = 0.90;
    private static final Pattern LINK = Pattern.compile("\\[[^\\]]*]\\([^)\\s]*\\)|https?://\\S+");
    private static final Pattern DOMAIN = Pattern.compile("^(https?://)?[\\p{L}0-9-]+(\\.[\\p{L}0-9-]+)+(/\\S*)?$");

    record GoldBrand(String name, List<String> variants, String sentiment, boolean recommended, int position) {}

    record Gold(String id, String locale, String answer, List<GoldBrand> brands) {}

    /** One answer's score; {@code error} is set when the extraction failed. */
    record AnswerScore(String id, String locale, int tp, int fp, int fn, int positionOk, int sentimentOk,
                       int recommendedOk, int groundingRejections, int citationOnly, List<String> falsePositives,
                       List<String> falseNegatives, List<String> wrongSentiment, String error) {}

    record Totals(int answers, int failed, int tp, int fp, int fn, int positionOk, int sentimentOk, int recommendedOk,
                  int groundingRejections, int citationOnly) {
        double precision() {
            return tp + fp == 0 ? 1.0 : (double) tp / (tp + fp);
        }

        double recall() {
            return tp + fn == 0 ? 1.0 : (double) tp / (tp + fn);
        }

        double positionAccuracy() {
            return tp == 0 ? 0.0 : (double) positionOk / tp;
        }

        double sentimentAccuracy() {
            return tp == 0 ? 0.0 : (double) sentimentOk / tp;
        }

        double recommendedAccuracy() {
            return tp == 0 ? 0.0 : (double) recommendedOk / tp;
        }

        boolean passes() {
            return precision() >= MIN_PRECISION && recall() >= MIN_RECALL;
        }
    }

    private EvalScorer() {}

    static AnswerScore failed(Gold gold, String error) {
        String prose = prose(gold.answer());
        List<String> fn = gold.brands().stream().filter(b -> inProse(prose, b)).map(GoldBrand::name).toList();
        return new AnswerScore(gold.id(), gold.locale(), 0, 0, fn.size(), 0, 0, 0, 0, gold.brands().size() - fn.size(),
                List.of(), fn, List.of(), error);
    }

    /** The answer folded, with citation links and bare URLs blanked out. */
    static String prose(String answer) {
        return MatchText.fold(LINK.matcher(answer).replaceAll(" "));
    }

    static boolean inProse(String prose, GoldBrand b) {
        if (appears(prose, b.name())) {
            return true;
        }
        return b.variants().stream().anyMatch(v -> appears(prose, v));
    }

    private static boolean appears(String prose, String form) {
        return PositionLocator.firstWord(prose, MatchText.fold(form)) != PositionLocator.ABSENT;
    }

    static AnswerScore score(Gold gold, List<ExtractedBrand> predicted, int dropped) {
        String prose = prose(gold.answer());
        Set<UUID> citationOnly = new java.util.HashSet<>();
        Map<UUID, GoldBrand> byId = new HashMap<>();
        List<MentionResolver.BrandKeys> keys = new ArrayList<>();
        for (GoldBrand b : gold.brands()) {
            UUID id = UUID.nameUUIDFromBytes((gold.id() + "\u0000" + b.name()).getBytes(java.nio.charset.StandardCharsets.UTF_8));
            byId.put(id, b);
            if (!inProse(prose, b)) {
                citationOnly.add(id);
            }
            Set<String> k = new LinkedHashSet<>();
            Set<String> domainKeys = new LinkedHashSet<>();
            Set<String> hosts = new LinkedHashSet<>();
            List<String> forms = new ArrayList<>(b.variants());
            forms.addFirst(b.name());
            for (String form : forms) {
                k.add(BrandNormalizer.name(form));
                k.addAll(MentionResolver.bracketKeys(form)); // same rule as the resolver (res-2)
                if (DOMAIN.matcher(form.strip()).matches()) {
                    String d = BrandNormalizer.domain(form);
                    k.add(d);
                    domainKeys.add(d);
                    hosts.add(host(form));
                }
            }
            k.remove("");
            keys.add(new MentionResolver.BrandKeys(id, MentionResolver.COMPETITOR, k, domainKeys, hosts));
        }

        // Same steps as ExtractionWorker: grounding, then drop names with no usable key.
        GroundingCheck.Result g = GroundingCheck.apply(gold.answer(), predicted);
        int rejections = g.rejections() + dropped;
        List<MentionResolver.Extracted> rows = new ArrayList<>();
        int position = 0;
        for (GroundingCheck.Grounded k : g.kept()) {
            String key = BrandNormalizer.name(k.brand().name());
            if (key.isEmpty()) {
                rejections++;
                continue;
            }
            ExtractedBrand b = k.brand();
            rows.add(new MentionResolver.Extracted(b.ordinal(), b.name(), key, b.domain(), b.sentiment(), b.recommended(), ++position));
        }
        List<MentionResolver.Mention> mentions = new MentionResolver(keys).mentions(rows);

        List<String> fp = new ArrayList<>();
        List<UUID> matchedInPredictedOrder = new ArrayList<>();
        Map<UUID, MentionResolver.Mention> matched = new HashMap<>();
        for (MentionResolver.Mention m : mentions) {
            if (m.brandId() == null) {
                if (appears(prose, m.extractedName())) {
                    fp.add(m.extractedName());
                }
            } else if (citationOnly.contains(m.brandId())) {
                continue;
            } else if (matched.putIfAbsent(m.brandId(), m) == null) {
                matchedInPredictedOrder.add(m.brandId());
            }
        }

        List<UUID> goldOrder = new ArrayList<>();
        List<String> fn = new ArrayList<>();
        for (MentionResolver.BrandKeys k : keys) {
            if (citationOnly.contains(k.brandId())) {
                continue;
            }
            if (matched.containsKey(k.brandId())) {
                goldOrder.add(k.brandId());
            } else {
                fn.add(byId.get(k.brandId()).name());
            }
        }

        int positionOk = 0;
        int sentimentOk = 0;
        int recommendedOk = 0;
        List<String> wrongSentiment = new ArrayList<>();
        for (int i = 0; i < goldOrder.size(); i++) {
            UUID id = goldOrder.get(i);
            GoldBrand b = byId.get(id);
            MentionResolver.Mention m = matched.get(id);
            if (matchedInPredictedOrder.indexOf(id) == i) {
                positionOk++;
            }
            if (b.sentiment().equals(m.sentiment())) {
                sentimentOk++;
            } else {
                wrongSentiment.add(b.name() + " (" + b.sentiment() + " → " + m.sentiment() + ")");
            }
            if (b.recommended() == m.recommended()) {
                recommendedOk++;
            }
        }
        return new AnswerScore(gold.id(), gold.locale(), goldOrder.size(), fp.size(), fn.size(), positionOk,
                sentimentOk, recommendedOk, rejections, citationOnly.size(), List.copyOf(fp), List.copyOf(fn), List.copyOf(wrongSentiment), null);
    }

    static Totals total(List<AnswerScore> scores) {
        int failed = 0, tp = 0, fp = 0, fn = 0, pos = 0, sent = 0, rec = 0, rej = 0, cit = 0;
        for (AnswerScore s : scores) {
            failed += s.error() == null ? 0 : 1;
            tp += s.tp();
            fp += s.fp();
            fn += s.fn();
            pos += s.positionOk();
            sent += s.sentimentOk();
            rec += s.recommendedOk();
            rej += s.groundingRejections();
            cit += s.citationOnly();
        }
        return new Totals(scores.size(), failed, tp, fp, fn, pos, sent, rec, rej, cit);
    }

    static Map<String, Totals> perLocale(List<AnswerScore> scores) {
        Map<String, List<AnswerScore>> groups = new TreeMap<>();
        scores.forEach(s -> groups.computeIfAbsent(s.locale(), k -> new ArrayList<>()).add(s));
        Map<String, Totals> out = new TreeMap<>();
        groups.forEach((k, v) -> out.put(k, total(v)));
        return out;
    }

    private static String host(String form) {
        String s = form.strip().toLowerCase(Locale.ROOT).replaceFirst("^https?://", "");
        int slash = s.indexOf('/');
        s = slash >= 0 ? s.substring(0, slash) : s;
        return s.startsWith("www.") ? s.substring(4) : s;
    }
}
