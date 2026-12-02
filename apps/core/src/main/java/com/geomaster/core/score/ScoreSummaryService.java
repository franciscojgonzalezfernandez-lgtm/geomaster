package com.geomaster.core.score;

import com.geomaster.core.accounts.AccountRepository;
import com.geomaster.core.api.InvalidInputException;
import com.geomaster.core.api.NotFoundException;
import com.geomaster.core.tenant.TenantContext;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Stream;

/**
 * The Overview's score summary (geo-score REQ-11..REQ-13, REQ-16). Computed on read over the window
 * of the project's latest analysed scan: unfiltered, it uses the same facts and seed as the stored
 * snapshot, so it returns the same numbers; filtered, the same calculator and sufficiency rule run on
 * the matching answers only (decision 3).
 */
@Service
public class ScoreSummaryService {

    public static final Set<String> ENGINES = Set.of("openai", "gemini", "claude");
    public static final Set<String> LOCALES = Set.of("en", "de", "fr", "es");
    public static final Set<String> TOPICS = Set.of("reviews", "pricing", "use_cases", "alternatives", "how_to", "comparison");

    private final AccountRepository accounts;
    private final ScoreReadRepository reads;
    private final WindowLoader windows;
    private final AnswerFactRepository facts;
    private final ScoreCalculator calculator;

    public ScoreSummaryService(AccountRepository accounts, ScoreReadRepository reads, WindowLoader windows,
                               AnswerFactRepository facts, ScoreCalculator calculator) {
        this.accounts = accounts;
        this.reads = reads;
        this.windows = windows;
        this.facts = facts;
        this.calculator = calculator;
    }

    public ScoreSummaryView summary(UUID projectId, String engine, String locale, String topic) {
        UUID account = TenantContext.accountId();
        accounts.findForMember(account, TenantContext.userId()).orElseThrow(() -> new NotFoundException("account"));
        var filters = new ScoreSummaryView.Filters(check("engine", engine, ENGINES), check("locale", locale, LOCALES),
                check("topic", topic, TOPICS));
        if (!reads.projectInAccount(account, projectId)) {
            throw new NotFoundException("project");
        }

        var window = windows.latestAnalysedScan(account, projectId).flatMap(end -> windows.endingAt(account, end));
        if (window.isEmpty()) {
            return empty(reads.scanActive(account, projectId) ? "scanning" : "no_data", filters);
        }
        ScoreWindow w = window.get();

        List<AnswerFact> matching = facts.facts(w).stream()
                .filter(f -> matches(filters, f.engine(), f.locale(), f.topic())).toList();
        int withoutData = facts.withoutData(w).stream()
                .filter(x -> matches(filters, x.engine(), x.locale(), x.topic()))
                .mapToInt(AnswerFactRepository.WithoutData::count).sum();
        AnswerFactRepository.Brands brands = facts.brands(w);
        Double technical = null; // pending until web-audit (decision 1)
        long seed = ScoreSeed.of(w.projectId(), w.endScanId(),
                calculator.weights().versionFor(technical != null), filterKey(filters));
        ScoreResult r = calculator.calculate(matching, brands.own(), brands.competitors(), technical, seed);
        List<UUID> ids = new ArrayList<>(brands.competitors());
        ids.add(brands.own());
        return view(w, filters, r, withoutData, reads.brandNames(w.accountId(), ids));
    }

    /** Must stay "" without filters: {@link ScoreSnapshotJob} seeds stored snapshots with "". */
    static String filterKey(ScoreSummaryView.Filters f) {
        if (f.engine() == null && f.locale() == null && f.topic() == null) {
            return "";
        }
        return "engine=" + Objects.toString(f.engine(), "") + ";locale=" + Objects.toString(f.locale(), "")
                + ";topic=" + Objects.toString(f.topic(), "");
    }

    private static boolean matches(ScoreSummaryView.Filters f, String engine, String locale, String topic) {
        return (f.engine() == null || f.engine().equals(engine))
                && (f.locale() == null || f.locale().equals(locale))
                && (f.topic() == null || f.topic().equals(topic));
    }

    private static String check(String field, String value, Set<String> allowed) {
        if (value == null || value.isBlank()) {
            return null;
        }
        if (!allowed.contains(value)) {
            throw new InvalidInputException(field, field + " must be one of " + allowed.stream().sorted().toList());
        }
        return value;
    }

    private ScoreSummaryView view(ScoreWindow w, ScoreSummaryView.Filters filters, ScoreResult r, int withoutData,
                                  Map<UUID, ScoreReadRepository.BrandName> names) {
        ScoreWindow.Scan end = w.scans().getLast();
        List<ScoreSummaryView.WindowScan> scans = w.scans().stream()
                .map(s -> new ScoreSummaryView.WindowScan(s.scanId(), s.finishedAt().atOffset(ZoneOffset.UTC), s.status()))
                .toList();
        List<ScoreSummaryView.AxisView> axes = r.axes().stream()
                .map(a -> new ScoreSummaryView.AxisView(a.axis().name().toLowerCase(Locale.ROOT), a.weight(),
                        a.status().name().toLowerCase(Locale.ROOT), estimate(a.estimate())))
                .toList();
        List<ScoreSummaryView.EngineView> engines = r.engines().stream()
                .map(e -> new ScoreSummaryView.EngineView(e.engine(), model(end, e.engine()), e.answers(), e.hits(),
                        estimate(e.presence())))
                .toList();
        List<ScoreSummaryView.BrandShareView> shares = new ArrayList<>();
        for (ScoreResult.BrandShare b : r.brands()) {
            ScoreReadRepository.BrandName n = names.get(b.brandId());
            String name = n == null ? null : n.name();
            shares.add(new ScoreSummaryView.BrandShareView(b.brandId(), name, b.own() ? "own" : "competitor",
                    b.mentions(), estimate(b.share())));
        }
        Map<String, String> models = new LinkedHashMap<>();
        Stream.of("openai", "gemini", "claude").forEach(e -> {
            String m = model(end, e);
            if (m != null) {
                models.put(e, m);
            }
        });
        return new ScoreSummaryView("ready", w.endScanId(), r.formulaVersion(), scans, filters, r.answers(), withoutData,
                Estimate.MIN_N, estimate(r.score()), axes, engines, shares, r.untrackedMentions(),
                new ScoreSummaryView.Versions(r.formulaVersion(), end.extractorVersion(), end.resolverVersion(), models));
    }

    private static ScoreSummaryView empty(String state, ScoreSummaryView.Filters filters) {
        return new ScoreSummaryView(state, null, null, List.of(), filters, 0, 0, Estimate.MIN_N,
                new ScoreSummaryView.EstimateView(null, null, null, 0, false), List.of(), List.of(), List.of(), 0, null);
    }

    /** Hides value and interval below the sufficiency threshold (REQ-4) and rounds to one decimal. */
    static ScoreSummaryView.EstimateView estimate(Estimate e) {
        if (!e.sufficient()) {
            return new ScoreSummaryView.EstimateView(null, null, null, e.n(), false);
        }
        return new ScoreSummaryView.EstimateView(round(e.value()), round(e.low()), round(e.high()), e.n(), true);
    }

    private static Double round(Double d) {
        return d == null ? null : BigDecimal.valueOf(d).setScale(1, RoundingMode.HALF_UP).doubleValue();
    }

    private static String model(ScoreWindow.Scan end, String engine) {
        return switch (engine) {
            case "openai" -> end.openaiModel();
            case "gemini" -> end.geminiModel();
            case "claude" -> end.claudeModel();
            default -> null;
        };
    }
}
