package com.geomaster.core.recommendations;

import com.geomaster.core.score.Axis;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * A gap found by {@link CandidateDetector} (recommendations Definitions, REQ-2): its type, the target
 * that makes its key, the measurement language, and the answers that show it.
 *
 * @param target           what the action is about (domain, competitor, topic, engine, brand name)
 * @param affected         the affected answers' unit ids
 * @param promptIds        the affected prompts
 * @param engines          the engines among the affected answers
 * @param secondary        the axis the action also moves (R, V or A), or null for presence only
 * @param secondaryGain    the reachable gain on that axis, 0–100 (before the 25 %/75 % assumption)
 * @param presenceReach    answers among the affected that do not name the own brand yet
 * @param windowAnswers    answers with data in the window (the presence denominator)
 * @param support          answers that show the gap best, for evidence (up to 3)
 */
public record Candidate(
        RecommendationType type,
        Map<String, String> target,
        String locale,
        List<UUID> affected,
        Set<UUID> promptIds,
        Set<String> engines,
        Axis secondary,
        double secondaryGain,
        int presenceReach,
        int windowAnswers,
        List<UUID> support) {

    public Candidate {
        target = Map.copyOf(target);
        affected = List.copyOf(affected);
        promptIds = Set.copyOf(promptIds);
        engines = Set.copyOf(engines);
        support = List.copyOf(support);
    }

    /** Stable identity across scans (REQ-12): type, language and the sorted target values. */
    public String key() {
        StringBuilder k = new StringBuilder(type.id()).append(':').append(locale);
        target.entrySet().stream().sorted(Map.Entry.comparingByKey())
                .forEach(e -> k.append(':').append(e.getKey()).append('=').append(e.getValue()));
        return k.toString();
    }
}
