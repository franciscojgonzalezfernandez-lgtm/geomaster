package com.geomaster.core.score;

import com.geomaster.core.observability.ScanTelemetry;
import io.opentelemetry.api.trace.Span;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.json.JsonMapper;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;

/**
 * Computes and stores the GEO Score snapshot of every analysed scan that lacks one for the current
 * formula (geo-score REQ-1, REQ-8, REQ-10, REQ-19). The extraction poller runs it after each scan
 * analysis sweep. Each scan is handled in one transaction under a row lock taken with SKIP LOCKED,
 * and the write replaces any earlier snapshot, so concurrent or repeated sweeps leave one snapshot.
 * No model is called.
 */
public class ScoreSnapshotJob {

    private static final Logger log = LoggerFactory.getLogger(ScoreSnapshotJob.class);

    private final ScoreSnapshotRepository snapshots;
    private final WindowLoader windows;
    private final AnswerFactRepository facts;
    private final ScoreCalculator calculator;
    private final ScanTelemetry telemetry;
    private final TransactionTemplate tx;
    private final JsonMapper json = JsonMapper.builder().build();

    public ScoreSnapshotJob(ScoreSnapshotRepository snapshots, WindowLoader windows, AnswerFactRepository facts,
                            ScoreCalculator calculator, ScanTelemetry telemetry, TransactionTemplate tx) {
        this.snapshots = snapshots;
        this.windows = windows;
        this.facts = facts;
        this.calculator = calculator;
        this.telemetry = telemetry;
        this.tx = tx;
    }

    private record Written(ScoreWindow window, ScoreResult result) {
    }

    /** Compute up to {@code limit} pending snapshots; returns how many were written. */
    public int computePending(int limit) {
        int n = 0;
        for (ScoreSnapshotRepository.ScanRef s : snapshots.pending(calculator.weights(), limit)) {
            Span span = telemetry.startScoreSnapshot(s.scanId(), s.accountId());
            try {
                Optional<Written> written = tx.execute(st -> compute(s));
                if (written != null && written.isPresent()) {
                    Written w = written.get();
                    telemetry.scoreSnapshotDone(span, w.window().projectId(), w.result().formulaVersion(),
                            w.window().scans().size(), w.result().answers());
                    n++;
                } else {
                    span.end(); // locked by another instance
                }
            } catch (RuntimeException e) {
                telemetry.scoreSnapshotFailed(span, e);
                log.warn("GEO Score snapshot for scan {} failed: {}", s.scanId(), e.toString());
            }
        }
        return n;
    }

    private Optional<Written> compute(ScoreSnapshotRepository.ScanRef s) {
        if (!snapshots.lock(s)) {
            return Optional.empty();
        }
        ScoreWindow w = windows.endingAt(s.accountId(), s.scanId()).orElseThrow(
                () -> new IllegalStateException("scan " + s.scanId() + " is not an analysed scan"));
        Weights weights = calculator.weights();
        AnswerFactRepository.Brands brands = facts.brands(w);
        // T is the latest successful web audit; without one T is pending (REQ-5, web-audit REQ-8).
        Optional<ScoreSnapshotRepository.Technical> audit = snapshots.technical(w.accountId(), w.projectId());
        Double technical = audit.map(ScoreSnapshotRepository.Technical::score).orElse(null);
        long seed = ScoreSeed.of(w.projectId(), w.endScanId(), weights.versionFor(technical != null), "");
        ScoreResult r = calculator.calculate(facts.facts(w), brands.own(), brands.competitors(), technical, seed);
        snapshots.replace(w, weights, r, facts.answersWithoutData(w), versions(w, r, audit));
        return Optional.of(new Written(w, r));
    }

    /** Versions the snapshot depends on (REQ-8): formula, the end scan's extractor, resolver and models, and the audit used for T. */
    private String versions(ScoreWindow w, ScoreResult r, Optional<ScoreSnapshotRepository.Technical> audit) {
        ScoreWindow.Scan end = w.scans().getLast();
        Map<String, String> models = new LinkedHashMap<>();
        if (end.openaiModel() != null) {
            models.put("openai", end.openaiModel());
        }
        if (end.geminiModel() != null) {
            models.put("gemini", end.geminiModel());
        }
        if (end.claudeModel() != null) {
            models.put("claude", end.claudeModel());
        }
        Map<String, Object> v = new LinkedHashMap<>();
        v.put("formula", r.formulaVersion());
        v.put("extractor", end.extractorVersion());
        v.put("resolver", end.resolverVersion());
        v.put("models", models);
        audit.ifPresent(a -> v.put("audit", Map.of("id", a.auditId().toString(), "version", a.version())));
        return json.writeValueAsString(v);
    }
}
