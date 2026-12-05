package com.geomaster.core.score;

import com.geomaster.core.accounts.Account;
import com.geomaster.core.accounts.AccountRepository;
import com.geomaster.core.api.InvalidInputException;
import com.geomaster.core.api.NotFoundException;
import com.geomaster.core.plans.Plans;
import com.geomaster.core.tenant.TenantContext;
import org.springframework.stereotype.Service;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

/**
 * The GEO Score history for the outlook chart (geo-score REQ-14, REQ-15). Reads stored snapshots
 * only, so every point is reproducible; the plan's {@code historyMonths} from {@code plans.json}
 * bounds how far back it goes (ADR-0010).
 */
@Service
public class ScoreHistoryService {

    static final List<String> ENGINES = List.of("openai", "gemini", "claude");

    private final AccountRepository accounts;
    private final ScoreReadRepository reads;
    private final Plans plans;
    private final Clock clock = Clock.systemUTC();
    private final JsonMapper json = JsonMapper.builder().build();

    public ScoreHistoryService(AccountRepository accounts, ScoreReadRepository reads, Plans plans) {
        this.accounts = accounts;
        this.reads = reads;
        this.plans = plans;
    }

    public ScoreHistoryView history(UUID projectId, String from) {
        UUID account = TenantContext.accountId();
        Account acct = accounts.findForMember(account, TenantContext.userId())
                .orElseThrow(() -> new NotFoundException("account"));
        Instant fromInstant = parseFrom(from);
        if (!reads.projectInAccount(account, projectId)) {
            throw new NotFoundException("project");
        }

        Integer months = plans.get(acct.planId()).historyMonths();
        Instant planCutOff = months == null || months == 0 ? null
                : clock.instant().atZone(ZoneOffset.UTC).minusMonths(months).toInstant();
        Instant since = latest(planCutOff, fromInstant);
        List<ScoreReadRepository.StoredPoint> stored = reads.snapshots(account, projectId, since);

        boolean limited;
        if (months != null && months == 0) {
            limited = stored.size() > 1;
            stored = stored.isEmpty() ? stored : List.of(stored.getLast());
        } else {
            limited = planCutOff != null && (fromInstant == null || fromInstant.isBefore(planCutOff))
                    && reads.snapshotBefore(account, projectId, planCutOff);
        }

        List<ScoreHistoryView.Point> points = stored.stream().map(ScoreHistoryService::point).toList();
        List<Versions> versions = stored.stream().map(p -> versions(p.versionsJson())).toList();
        return new ScoreHistoryView(points, markers(versions), months, limited,
                projection(points, reads.openRecommendationPoints(account, projectId)));
    }

    /** Steps ahead the projection covers (recommendations REQ-19). */
    static final int PROJECTION_STEPS = 4;

    /**
     * Current score plus the open recommendations' point ranges, capped at 100 (recommendations
     * REQ-19, geo-score REQ-15); null without a sufficient latest point or without open ranges.
     */
    static ScoreHistoryView.Projection projection(List<ScoreHistoryView.Point> points, double[] open) {
        if (points.isEmpty() || points.getLast().value() == null || open[1] <= 0) {
            return null;
        }
        double current = points.getLast().value();
        double room = Math.max(0, 100 - current);
        return new ScoreHistoryView.Projection(PROJECTION_STEPS, round1(current + Math.min(open[0], room)),
                round1(current + Math.min(open[1], room)));
    }

    private static double round1(double v) {
        return Math.round(v * 10) / 10.0;
    }

    /** The versions of one snapshot that a marker compares. */
    record Versions(String formula, String extractor, String resolver, List<String> models) {
        String model(String engine) {
            return models.get(ENGINES.indexOf(engine));
        }
    }

    /** One marker per point whose versions differ from the previous point's (REQ-14). */
    static List<ScoreHistoryView.Marker> markers(List<Versions> versions) {
        List<ScoreHistoryView.Marker> markers = new ArrayList<>();
        for (int i = 1; i < versions.size(); i++) {
            Versions prev = versions.get(i - 1);
            Versions cur = versions.get(i);
            List<ScoreHistoryView.Change> changes = new ArrayList<>();
            change(changes, "formula", null, prev.formula(), cur.formula());
            change(changes, "extractor", null, prev.extractor(), cur.extractor());
            change(changes, "resolver", null, prev.resolver(), cur.resolver());
            for (String engine : ENGINES) {
                change(changes, "model", engine, prev.model(engine), cur.model(engine));
            }
            if (!changes.isEmpty()) {
                markers.add(new ScoreHistoryView.Marker(i, changes));
            }
        }
        return markers;
    }

    private static void change(List<ScoreHistoryView.Change> out, String kind, String engine, String from, String to) {
        if (!Objects.equals(from, to)) {
            out.add(new ScoreHistoryView.Change(kind, engine, from, to));
        }
    }

    private Versions versions(String raw) {
        JsonNode v = json.readTree(raw);
        JsonNode models = v.path("models");
        List<String> perEngine = ENGINES.stream().map(e -> text(models.path(e))).toList();
        return new Versions(text(v.path("formula")), text(v.path("extractor")), text(v.path("resolver")),
                new ArrayList<>(perEngine));
    }

    private static String text(JsonNode n) {
        return n.isMissingNode() || n.isNull() ? null : n.asString();
    }

    private static ScoreHistoryView.Point point(ScoreReadRepository.StoredPoint p) {
        boolean sufficient = p.scoreN() >= Estimate.MIN_N && p.score() != null;
        return new ScoreHistoryView.Point(p.scanId(), p.finishedAt().atOffset(ZoneOffset.UTC), p.formulaVersion(),
                sufficient ? round(p.score()) : null, sufficient ? round(p.low()) : null,
                sufficient ? round(p.high()) : null, p.scoreN(), sufficient);
    }

    private static Double round(BigDecimal d) {
        return d == null ? null : d.setScale(1, RoundingMode.HALF_UP).doubleValue();
    }

    private static Instant parseFrom(String from) {
        if (from == null || from.isBlank()) {
            return null;
        }
        try {
            return LocalDate.parse(from).atStartOfDay(ZoneOffset.UTC).toInstant();
        } catch (DateTimeParseException e) {
            throw new InvalidInputException("from", "from must be a date (YYYY-MM-DD)");
        }
    }

    private static Instant latest(Instant a, Instant b) {
        if (a == null) {
            return b;
        }
        return b == null || a.isAfter(b) ? a : b;
    }
}
