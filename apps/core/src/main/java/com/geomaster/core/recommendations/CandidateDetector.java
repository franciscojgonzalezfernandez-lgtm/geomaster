package com.geomaster.core.recommendations;

import com.geomaster.core.recommendations.CandidateInput.Answer;
import com.geomaster.core.score.Axis;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.stream.Collectors;

/**
 * Deterministic rules from window facts to candidates (recommendations REQ-1, REQ-2, REQ-5). Pure: the
 * same input always gives the same candidates in the same order; no model, no database.
 */
public final class CandidateDetector {

    private static final int SUPPORT = 3;

    private final Thresholds t;

    public CandidateDetector(Thresholds thresholds) {
        this.t = thresholds;
    }

    /** True when the window has enough answers with data for any candidate (REQ-5). */
    public boolean sufficient(CandidateInput input) {
        return input.answers().size() >= t.minWindow();
    }

    public List<Candidate> detect(CandidateInput input) {
        if (!sufficient(input)) {
            return List.of();
        }
        Window w = new Window(input);
        List<Candidate> out = new ArrayList<>();
        for (var byLocale : group(input.answers(), Answer::locale).entrySet()) {
            String locale = byLocale.getKey();
            List<Answer> answers = byLocale.getValue();
            enterCitedSources(w, locale, answers, out);
            Map<String, List<Answer>> byTopic = group(answers, Answer::topic);
            for (var topic : byTopic.entrySet()) {
                if (topic.getValue().size() < t.minGroup()) {
                    continue;
                }
                closeCompetitorGap(w, locale, topic.getKey(), topic.getValue(), out);
                lowPresenceContent(w, locale, topic.getKey(), topic.getValue(), out);
                amplifyPositive(w, locale, topic.getKey(), topic.getValue(), out);
                increaseProminence(w, locale, topic.getKey(), topic.getValue(), out);
            }
            increaseVisibility(w, locale, answers, out);
            quoteBlock(w, locale, answers, out);
            trackEmerging(w, locale, answers, out);
        }
        technical(w, input, out);
        return out;
    }

    /**
     * One candidate per failed or partial web audit check (web-audit REQ-9). Site-wide, so no affected
     * answers; it is filed under the window's main measurement language.
     */
    private static void technical(Window w, CandidateInput input, List<Candidate> out) {
        if (input.technical().isEmpty()) {
            return;
        }
        String locale = input.answers().stream()
                .collect(Collectors.groupingBy(Answer::locale, TreeMap::new, Collectors.counting()))
                .entrySet().stream().max(Map.Entry.<String, Long>comparingByValue()
                        .thenComparing(Map.Entry.comparingByKey(Comparator.reverseOrder())))
                .map(Map.Entry::getKey).orElseThrow();
        for (CandidateInput.TechnicalCheck c : input.technical()) {
            out.add(candidate(w, RecommendationType.TECHNICAL, Map.of("check", c.id()), locale, List.of(),
                    Axis.TECHNICAL, c.gain(), 0));
        }
    }

    /** Third-party domain cited in ≥ N answers that name a competitor and not the own brand. */
    private void enterCitedSources(Window w, String locale, List<Answer> answers, List<Candidate> out) {
        List<Answer> lost = answers.stream()
                .filter(a -> !a.ownNamed() && !a.competitorPositions().isEmpty()).toList();
        Map<String, List<Answer>> byDomain = new TreeMap<>();
        for (Answer a : lost) {
            a.citations().stream().filter(c -> "third_party".equals(c.cls())).map(CandidateInput.Cited::domain)
                    .distinct().forEach(d -> byDomain.computeIfAbsent(d, k -> new ArrayList<>()).add(a));
        }
        byDomain.forEach((domain, affected) -> {
            if (affected.size() >= t.citedSources()) {
                double gain = w.withCitations == 0 ? 0 : 100.0 * affected.size() / w.withCitations;
                out.add(candidate(w, RecommendationType.ENTER_CITED_SOURCES, Map.of("domain", domain), locale,
                        affected, Axis.AUTHORITY, gain));
            }
        });
    }

    /** A competitor named first in ≥ gapShare of a topic's own-absent answers. */
    private void closeCompetitorGap(Window w, String locale, String topic, List<Answer> answers,
                                    List<Candidate> out) {
        List<Answer> absent = answers.stream().filter(a -> !a.ownNamed()).toList();
        if (absent.isEmpty()) {
            return;
        }
        Map<UUID, List<Answer>> byLeader = new TreeMap<>();
        Map<UUID, String> names = new LinkedHashMap<>();
        for (Answer a : absent) {
            UUID first = a.firstCompetitor();
            if (first != null) {
                byLeader.computeIfAbsent(first, k -> new ArrayList<>()).add(a);
                names.putIfAbsent(first, a.competitorNames().getOrDefault(first, first.toString()));
            }
        }
        byLeader.forEach((competitor, affected) -> {
            if (affected.size() >= t.minGroup() && (double) affected.size() / absent.size() >= t.gapShare()) {
                double gain = w.brandMentions == 0 ? 0 : 100.0 * affected.size() / (w.brandMentions + affected.size());
                out.add(candidate(w, RecommendationType.CLOSE_COMPETITOR_GAP,
                        Map.of("competitorId", competitor.toString(), "competitor", names.get(competitor),
                                "topic", topic),
                        locale, affected, Axis.SHARE_OF_VOICE, gain));
            }
        });
    }

    /** FAQ for how-to/reviews, comparison content for comparison/alternatives, when presence is low. */
    private void lowPresenceContent(Window w, String locale, String topic, List<Answer> answers,
                                    List<Candidate> out) {
        RecommendationType type = switch (topic) {
            case "how_to", "reviews" -> RecommendationType.CREATE_FAQ;
            case "comparison", "alternatives" -> RecommendationType.COMPARISON_CONTENT;
            default -> null;
        };
        if (type != null && presence(answers) < t.lowPresence()) {
            out.add(candidate(w, type, Map.of("topic", topic), locale, answers, null, 0));
        }
    }

    /** Own mentions mostly positive but presence still below the ceiling. */
    private void amplifyPositive(Window w, String locale, String topic, List<Answer> answers, List<Candidate> out) {
        List<Answer> named = answers.stream().filter(Answer::ownNamed).toList();
        if (named.isEmpty() || presence(answers) >= t.amplifyCeiling()) {
            return;
        }
        long positive = named.stream().filter(a -> "positive".equals(a.ownSentiment())).count();
        if ((double) positive / named.size() >= t.positiveShare()) {
            out.add(candidate(w, RecommendationType.AMPLIFY_POSITIVE, Map.of("topic", topic), locale, answers,
                    null, 0));
        }
    }

    /** Presence is fine but the brand comes late: mean own position above the threshold. */
    private void increaseProminence(Window w, String locale, String topic, List<Answer> answers,
                                    List<Candidate> out) {
        List<Answer> named = answers.stream().filter(Answer::ownNamed).toList();
        if (named.isEmpty() || presence(answers) < t.prominenceFloor()) {
            return;
        }
        double meanPosition = named.stream().mapToInt(Answer::ownPosition).average().orElse(0);
        if (meanPosition > t.prominencePosition()) {
            List<Answer> late = named.stream().filter(a -> a.ownPosition() > 1).toList();
            double lost = late.stream().mapToDouble(a -> 1 - prominence(a.ownPosition())).sum();
            double gain = w.ownMentions == 0 ? 0 : 100.0 * lost / w.ownMentions;
            out.add(candidate(w, RecommendationType.INCREASE_PROMINENCE, Map.of("topic", topic), locale, late,
                    Axis.PROMINENCE, gain));
        }
    }

    /** One engine's presence trails the best engine's by ≥ engineGap. */
    private void increaseVisibility(Window w, String locale, List<Answer> answers, List<Candidate> out) {
        Map<String, List<Answer>> byEngine = group(answers, Answer::engine);
        byEngine.values().removeIf(list -> list.size() < t.minGroup());
        if (byEngine.size() < 2) {
            return;
        }
        double best = byEngine.values().stream().mapToDouble(CandidateDetector::presence).max().orElse(0);
        byEngine.forEach((engine, list) -> {
            double p = presence(list);
            if (best - p >= t.engineGap()) {
                int reach = (int) Math.round((best - p) * list.size());
                out.add(candidate(w, RecommendationType.INCREASE_VISIBILITY, Map.of("engine", engine), locale,
                        list, null, 0, reach));
            }
        });
    }

    /** The own domain is cited in few of the answers that name the own brand. */
    private void quoteBlock(Window w, String locale, List<Answer> answers, List<Candidate> out) {
        List<Answer> named = answers.stream().filter(Answer::ownNamed).toList();
        if (named.size() < t.minGroup()) {
            return;
        }
        long citing = named.stream().filter(Answer::citesOwn).count();
        if ((double) citing / named.size() < t.quoteShare()) {
            List<Answer> affected = named.stream().filter(Predicate.not(Answer::citesOwn)).toList();
            long withCitations = affected.stream().filter(a -> !a.citations().isEmpty()).count();
            double gain = w.withCitations == 0 ? 0 : 100.0 * withCitations / w.withCitations;
            out.add(candidate(w, RecommendationType.QUOTE_BLOCK, Map.of("domain", w.ownDomain), locale, affected,
                    Axis.AUTHORITY, gain));
        }
    }

    /** An untracked brand named in ≥ emergingShare of a language's answers. */
    private void trackEmerging(Window w, String locale, List<Answer> answers, List<Candidate> out) {
        Map<String, List<Answer>> byBrand = new TreeMap<>();
        Map<String, String> display = new LinkedHashMap<>();
        for (Answer a : answers) {
            a.untracked().stream().map(n -> n.strip()).filter(n -> !n.isEmpty()).distinct().forEach(n -> {
                String key = n.toLowerCase(java.util.Locale.ROOT);
                display.putIfAbsent(key, n);
                byBrand.computeIfAbsent(key, k -> new ArrayList<>()).add(a);
            });
        }
        byBrand.forEach((key, affected) -> {
            Set<Answer> unique = new LinkedHashSet<>(affected);
            if (unique.size() >= t.minGroup() && (double) unique.size() / answers.size() >= t.emergingShare()) {
                out.add(candidate(w, RecommendationType.TRACK_EMERGING_COMPETITOR, Map.of("brand", display.get(key)),
                        locale, List.copyOf(unique), null, 0));
            }
        });
    }

    private static Candidate candidate(Window w, RecommendationType type, Map<String, String> target, String locale,
                                       List<Answer> affected, Axis secondary, double gain) {
        int reach = (int) affected.stream().filter(a -> !a.ownNamed()).count();
        return candidate(w, type, target, locale, affected, secondary, gain, reach);
    }

    private static Candidate candidate(Window w, RecommendationType type, Map<String, String> target, String locale,
                                       List<Answer> affected, Axis secondary, double gain, int reach) {
        return new Candidate(type, target, locale,
                affected.stream().map(Answer::unitId).toList(),
                affected.stream().map(Answer::promptId).collect(Collectors.toCollection(LinkedHashSet::new)),
                affected.stream().map(Answer::engine).collect(Collectors.toCollection(LinkedHashSet::new)),
                secondary, Math.min(100, gain), reach, w.total,
                affected.stream().map(Answer::unitId).limit(SUPPORT).toList());
    }

    static double presence(List<Answer> answers) {
        return answers.isEmpty() ? 0 : (double) answers.stream().filter(Answer::ownNamed).count() / answers.size();
    }

    /** PRD prominence of one mention: max(0, 1 − (position − 1) / 5). */
    static double prominence(int position) {
        return Math.max(0, 1 - (position - 1) / 5.0);
    }

    private static <K> Map<K, List<Answer>> group(List<Answer> answers, Function<Answer, K> key) {
        return answers.stream().collect(Collectors.groupingBy(key, TreeMap::new, Collectors.toList()));
    }

    /** Window-wide denominators the secondary axis gains use. */
    private static final class Window {
        final int total;
        final int withCitations;
        final int ownMentions;
        final int brandMentions;
        final String ownDomain;

        Window(CandidateInput input) {
            List<Answer> all = input.answers();
            total = all.size();
            withCitations = (int) all.stream().filter(a -> !a.citations().isEmpty()).count();
            ownMentions = (int) all.stream().filter(Answer::ownNamed).count();
            brandMentions = ownMentions + all.stream().mapToInt(a -> a.competitorPositions().size()).sum();
            ownDomain = input.ownDomain();
        }
    }
}
