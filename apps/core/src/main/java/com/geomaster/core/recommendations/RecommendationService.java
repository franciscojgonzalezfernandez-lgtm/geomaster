package com.geomaster.core.recommendations;

import com.geomaster.core.accounts.Account;
import com.geomaster.core.accounts.AccountRepository;
import com.geomaster.core.api.InvalidInputException;
import com.geomaster.core.api.NotFoundException;
import com.geomaster.core.plans.Plan;
import com.geomaster.core.plans.Plans;
import com.geomaster.core.recommendations.RecommendationTransitionException.Kind;
import com.geomaster.core.recommendations.RecommendationViews.RecommendationAffectedPrompt;
import com.geomaster.core.recommendations.RecommendationViews.RecommendationDetail;
import com.geomaster.core.recommendations.RecommendationViews.RecommendationEvidence;
import com.geomaster.core.recommendations.RecommendationViews.RecommendationList;
import com.geomaster.core.recommendations.RecommendationViews.RecommendationPresence;
import com.geomaster.core.recommendations.RecommendationViews.RecommendationSummary;
import com.geomaster.core.recommendations.RecommendationViews.RecommendationVerification;
import com.geomaster.core.tenant.TenantContext;
import org.springframework.stereotype.Service;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Recommendations API (recommendations REQ-17, REQ-20, REQ-21): the list with the plan's visible cap,
 * one recommendation with its evidence, and status changes along the lifecycle. Account-scoped.
 */
@Service
public class RecommendationService {

    static final Set<String> STATUSES = Set.of("open", "in_progress", "done", "verified", "no_impact", "dismissed");
    static final Set<String> TYPES = Set.copyOf(Arrays.stream(RecommendationType.values())
            .map(RecommendationType::id).toList());
    static final Set<String> LOCALES = Set.of("en", "de", "fr", "es");
    static final Set<String> ENGINES = Set.of("openai", "gemini", "claude");
    static final Set<String> ACTIVE = Set.of("open", "in_progress");

    /** Allowed moves (REQ-21): open ↔ in_progress → done, any → dismissed, dismissed → open. */
    static final Map<String, Set<String>> TRANSITIONS = Map.of(
            "open", Set.of("in_progress", "done", "dismissed"),
            "in_progress", Set.of("open", "done", "dismissed"),
            "done", Set.of("dismissed"),
            "verified", Set.of("dismissed"),
            "no_impact", Set.of("dismissed"),
            "dismissed", Set.of("open"));

    private final RecommendationReadRepository repo;
    private final AccountRepository accounts;
    private final Plans plans;
    private final AffectedPresence presence;
    private final TranslationService translations;
    private final JsonMapper json = JsonMapper.builder().build();

    public RecommendationService(RecommendationReadRepository repo, AccountRepository accounts, Plans plans,
                                 AffectedPresence presence, TranslationService translations) {
        this.presence = presence;
        this.translations = translations;
        this.repo = repo;
        this.accounts = accounts;
        this.plans = plans;
    }

    public RecommendationList list(UUID projectId, String status, String type, String locale, String engine,
                                   String acceptLanguage) {
        UUID account = TenantContext.accountId();
        Plan plan = plan(account);
        status = check("status", status, STATUSES);
        type = check("type", type, TYPES);
        locale = check("locale", locale, LOCALES);
        engine = check("engine", engine, ENGINES);
        project(account, projectId);
        String lang = language(acceptLanguage);

        var run = repo.latestRun(account, projectId);
        String state = run.isEmpty() ? (repo.hasAnalysedScan(account, projectId) ? "pending" : "no_data")
                : "skipped".equals(run.get().status()) ? "insufficient_data"
                : "done".equals(run.get().status()) ? "ready" : "pending";

        Integer cap = plan.recommendationsVisible();
        int active = 0;
        int hidden = 0;
        List<RecommendationSummary> items = new ArrayList<>();
        for (RecommendationReadRepository.Stored s : repo.list(account, projectId)) {
            if (ACTIVE.contains(s.status())) {
                active++;
                if (cap != null && active > cap) {
                    hidden++;
                    continue;
                }
            }
            if (status == null ? "dismissed".equals(s.status()) : !status.equals(s.status())) {
                continue;
            }
            RecommendationSummary summary = summary(s, lang);
            translateIfMissing(account, projectId, s.id(), summary, lang);
            if ((type == null || type.equals(s.type())) && (locale == null || locale.equals(s.locale()))
                    && (engine == null || summary.engines().contains(engine))) {
                items.add(summary);
            }
        }
        return new RecommendationList(state, run.map(RecommendationReadRepository.LatestRun::scanId).orElse(null),
                items, hidden, cap, plan.recommendationVerification());
    }

    public RecommendationDetail get(UUID projectId, UUID id, String acceptLanguage) {
        UUID account = TenantContext.accountId();
        project(account, projectId);
        return detail(account, projectId, stored(account, projectId, id), language(acceptLanguage));
    }

    public RecommendationDetail changeStatus(UUID projectId, UUID id, String to, String acceptLanguage) {
        UUID account = TenantContext.accountId();
        Plan plan = plan(account);
        if (to == null || !Set.of("open", "in_progress", "done", "dismissed").contains(to)) {
            throw new InvalidInputException("status", "status must be one of [dismissed, done, in_progress, open]");
        }
        project(account, projectId);
        RecommendationReadRepository.Stored s = stored(account, projectId, id);
        if (!TRANSITIONS.getOrDefault(s.status(), Set.of()).contains(to)) {
            throw new RecommendationTransitionException(Kind.INVALID_TRANSITION,
                    "A recommendation cannot move from " + s.status() + " to " + to);
        }
        if ("done".equals(to) && !plan.recommendationVerification()) {
            throw new RecommendationTransitionException(Kind.VERIFICATION,
                    "Plan '" + plan.id() + "' does not offer marking recommendations done and verifying them");
        }
        String baseline = "done".equals(to) ? baseline(account, projectId, s) : null;
        if (!repo.changeStatus(account, projectId, id, s.status(), to, baseline)) {
            throw new RecommendationTransitionException(Kind.INVALID_TRANSITION,
                    "The recommendation changed meanwhile; reload it");
        }
        return detail(account, projectId, stored(account, projectId, id), language(acceptLanguage));
    }

    /** Own-brand presence over the affected answers in the current window (REQ-13). */
    private String baseline(UUID account, UUID projectId, RecommendationReadRepository.Stored s) {
        AffectedPresence.Count c = presence.current(account, projectId, s.affected())
                .orElse(new AffectedPresence.Count(0, 0, null));
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("hits", c.hits());
        m.put("n", c.n());
        m.put("endScanId", c.endScanId() == null ? null : c.endScanId().toString());
        return json.writeValueAsString(m);
    }

    private Plan plan(UUID account) {
        Account a = accounts.findForMember(account, TenantContext.userId())
                .orElseThrow(() -> new NotFoundException("account"));
        return plans.get(a.planId());
    }

    private void project(UUID account, UUID projectId) {
        if (!repo.projectInAccount(account, projectId)) {
            throw new NotFoundException("project");
        }
    }

    private RecommendationReadRepository.Stored stored(UUID account, UUID projectId, UUID id) {
        return repo.get(account, projectId, id).orElseThrow(() -> new NotFoundException("recommendation"));
    }

    /** The interface language asked for (first Accept-Language tag we serve), else English. */
    static String language(String acceptLanguage) {
        if (acceptLanguage != null) {
            for (String part : acceptLanguage.split(",")) {
                String tag = part.split(";")[0].strip().toLowerCase(Locale.ROOT);
                String lang = tag.length() >= 2 ? tag.substring(0, 2) : tag;
                if (LOCALES.contains(lang)) {
                    return lang;
                }
            }
        }
        return "en";
    }

    /** Model text served in another language than asked: translate it once for next time (REQ-9). */
    private void translateIfMissing(UUID account, UUID projectId, UUID id, RecommendationSummary summary, String lang) {
        if ("model".equals(summary.textSource()) && !lang.equals(summary.textLocale())) {
            translations.request(account, projectId, id, lang);
        }
    }

    /** The text in {@code lang}, else the first language stored; null for template text. */
    record Text(String source, String locale, JsonNode body) {
    }

    Text text(String raw, String lang) {
        JsonNode t = json.readTree(raw);
        String source = t.path("source").asString("template");
        JsonNode locales = t.path("locales");
        if (!"model".equals(source) || !locales.isObject() || locales.isEmpty()) {
            return new Text("template", null, null);
        }
        if (locales.has(lang)) {
            return new Text(source, lang, locales.get(lang));
        }
        String first = locales.propertyNames().iterator().next();
        return new Text(source, first, locales.get(first));
    }

    RecommendationSummary summary(RecommendationReadRepository.Stored s, String lang) {
        Text text = text(s.text(), lang);
        JsonNode affected = json.readTree(s.affected());
        Set<String> engines = new LinkedHashSet<>();
        affected.path("cells").forEach(c -> engines.add(c.path("engine").asString()));
        Map<String, String> target = new LinkedHashMap<>();
        json.readTree(s.target()).properties().forEach(e -> target.put(e.getKey(), e.getValue().asString()));
        return new RecommendationSummary(s.id(), s.key(), s.type(), target, s.locale(), s.status(),
                s.priority().doubleValue(), s.label(), s.impact(), s.effort(), s.confidence(),
                s.pointsLow().doubleValue(), s.pointsHigh().doubleValue(), affected.path("answers").asInt(),
                List.copyOf(engines), s.scansOpen(), s.statusChangedAt(), text.source(), text.locale(),
                text.body() == null ? null : text.body().path("title").asString());
    }

    private RecommendationDetail detail(UUID account, UUID projectId, RecommendationReadRepository.Stored s,
                                        String lang) {
        RecommendationSummary summary = summary(s, lang);
        translateIfMissing(account, projectId, s.id(), summary, lang);
        Text text = text(s.text(), lang);

        List<UUID> units = new ArrayList<>();
        JsonNode evidence = json.readTree(s.evidence());
        evidence.forEach(e -> units.add(UUID.fromString(e.path("unitId").asString())));
        Map<UUID, RecommendationReadRepository.UnitInfo> info = repo.units(account, units);
        List<RecommendationEvidence> ev = new ArrayList<>();
        for (JsonNode e : evidence) {
            UUID unit = UUID.fromString(e.path("unitId").asString());
            var u = info.get(unit);
            ev.add(new RecommendationEvidence(unit, e.path("quote").asString(), e.path("source").asString("excerpt"),
                    u == null ? null : u.engine(), u == null ? null : u.promptText()));
        }

        JsonNode cells = json.readTree(s.affected()).path("cells");
        List<UUID> promptIds = new ArrayList<>();
        cells.forEach(c -> promptIds.add(UUID.fromString(c.path("promptId").asString())));
        Map<UUID, String> prompts = repo.promptTexts(account, promptIds.stream().distinct().toList());
        List<RecommendationAffectedPrompt> affected = new ArrayList<>();
        for (JsonNode c : cells) {
            UUID p = UUID.fromString(c.path("promptId").asString());
            affected.add(new RecommendationAffectedPrompt(p, prompts.get(p), c.path("engine").asString(),
                    c.path("locale").asString(), c.path("answers").asInt(), c.path("ownNamed").asInt()));
        }

        List<String> assumptions = new ArrayList<>();
        if (text.body() != null) {
            text.body().path("assumptions").forEach(a -> assumptions.add(a.asString()));
        }
        return new RecommendationDetail(summary,
                text.body() == null ? null : text.body().path("whyItMatters").asString(),
                text.body() == null ? null : text.body().path("startHere").asString(),
                assumptions, ev, affected, repo.citedDomains(account, units), verification(s, plan(account)));
    }

    /** Stored verification (REQ-15): waiting, verified or no_impact; null until a scan after done is analysed. */
    RecommendationVerification verification(RecommendationReadRepository.Stored s, Plan plan) {
        if (!plan.recommendationVerification() || s.verification() == null) {
            return null;
        }
        JsonNode v = json.readTree(s.verification());
        JsonNode decided = v.path("decidedAt");
        return new RecommendationVerification(v.path("outcome").asString(), side(v.path("before")),
                v.path("after").isObject() ? side(v.path("after")) : null, num(v.path("diff")), num(v.path("diffLow")),
                num(v.path("diffHigh")), v.path("scans").asInt(),
                decided.isString() ? OffsetDateTime.parse(decided.asString()) : null);
    }

    private static RecommendationPresence side(JsonNode n) {
        return new RecommendationPresence(n.path("hits").asInt(), n.path("n").asInt(), num(n.path("value")),
                num(n.path("low")), num(n.path("high")));
    }

    private static Double num(JsonNode n) {
        return n.isNumber() ? n.asDouble() : null;
    }

    static String check(String field, String value, Set<String> allowed) {
        if (value == null || value.isBlank()) {
            return null;
        }
        if (!allowed.contains(value)) {
            throw new InvalidInputException(field, field + " must be one of " + allowed.stream().sorted().toList());
        }
        return value;
    }
}
