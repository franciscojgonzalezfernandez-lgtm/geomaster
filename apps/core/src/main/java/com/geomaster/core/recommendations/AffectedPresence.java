package com.geomaster.core.recommendations;

import com.geomaster.core.score.AnswerFact;
import com.geomaster.core.score.AnswerFactRepository;
import com.geomaster.core.score.ScoreWindow;
import com.geomaster.core.score.WindowLoader;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Own-brand presence over a recommendation's affected answers (prompt × engine × language cells), for
 * the baseline at {@code done} and the comparison after it (recommendations REQ-13, REQ-14). Counts
 * answers with data exactly as the score does.
 */
@Component
public class AffectedPresence {

    /** {@code hits} of {@code n} affected answers name the own brand; {@code endScanId} ends the window read. */
    public record Count(int hits, int n, UUID endScanId) {
    }

    private final WindowLoader windows;
    private final AnswerFactRepository facts;
    private final JsonMapper json = JsonMapper.builder().build();

    public AffectedPresence(WindowLoader windows, AnswerFactRepository facts) {
        this.windows = windows;
        this.facts = facts;
    }

    /** Over the project's current window; empty when it has no analysed scan. */
    public Optional<Count> current(UUID accountId, UUID projectId, String affectedJson) {
        return windows.latestAnalysedScan(accountId, projectId)
                .flatMap(end -> windows.endingAt(accountId, end))
                .map(w -> count(w, affectedJson));
    }

    /** Over the given analysed scans of the project (pooled), e.g. the scans since {@code done}. */
    public Count over(UUID accountId, UUID projectId, List<UUID> scanIds, String affectedJson) {
        if (scanIds.isEmpty()) {
            return new Count(0, 0, null);
        }
        List<ScoreWindow.Scan> scans = scanIds.stream()
                .map(id -> new ScoreWindow.Scan(id, null, null, null, null, null, null, null)).toList();
        return count(new ScoreWindow(accountId, projectId, scanIds.getLast(), scans), affectedJson);
    }

    private Count count(ScoreWindow w, String affectedJson) {
        record Cell(String prompt, String engine, String locale) {}
        Set<Cell> cells = new HashSet<>();
        for (JsonNode c : json.readTree(affectedJson).path("cells")) {
            cells.add(new Cell(c.path("promptId").asString(), c.path("engine").asString(), c.path("locale").asString()));
        }
        int hits = 0;
        int n = 0;
        for (AnswerFact f : facts.facts(w)) {
            if (cells.contains(new Cell(f.promptId().toString(), f.engine(), f.locale()))) {
                n++;
                if (f.ownPosition() != null) {
                    hits++;
                }
            }
        }
        return new Count(hits, n, w.endScanId());
    }
}
