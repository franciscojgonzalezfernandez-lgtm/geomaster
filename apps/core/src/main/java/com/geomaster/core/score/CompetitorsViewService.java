package com.geomaster.core.score;

import com.geomaster.core.accounts.AccountRepository;
import com.geomaster.core.api.NotFoundException;
import com.geomaster.core.tenant.TenantContext;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;

/**
 * The Competitors view (dashboard REQ-5, REQ-7, REQ-8) over the same window and filters as
 * {@link ScoreSummaryService}. Overall share of voice uses the calculator's denominator (own hits plus
 * every tracked competitor mention), so it agrees with the summary's share of voice.
 */
@Service
public class CompetitorsViewService {

    static final List<String> LOCALE_ORDER = List.of("en", "de", "fr", "es");

    private final AccountRepository accounts;
    private final ScoreReadRepository reads;
    private final WindowLoader windows;
    private final AnswerFactRepository facts;
    private final JdbcClient db;

    public CompetitorsViewService(AccountRepository accounts, ScoreReadRepository reads, WindowLoader windows,
                                  AnswerFactRepository facts, JdbcClient db) {
        this.accounts = accounts;
        this.reads = reads;
        this.windows = windows;
        this.facts = facts;
        this.db = db;
    }

    public CompetitorsView view(UUID projectId, String engine, String locale, String topic) {
        UUID account = TenantContext.accountId();
        accounts.findForMember(account, TenantContext.userId()).orElseThrow(() -> new NotFoundException("account"));
        var filters = new ScoreSummaryView.Filters(
                ScoreSummaryService.check("engine", engine, ScoreSummaryService.ENGINES),
                ScoreSummaryService.check("locale", locale, ScoreSummaryService.LOCALES),
                ScoreSummaryService.check("topic", topic, ScoreSummaryService.TOPICS));
        if (!reads.projectInAccount(account, projectId)) {
            throw new NotFoundException("project");
        }
        var window = windows.latestAnalysedScan(account, projectId).flatMap(end -> windows.endingAt(account, end));
        if (window.isEmpty()) {
            String state = reads.scanActive(account, projectId) ? "scanning" : "no_data";
            return new CompetitorsView(state, null, filters, Estimate.MIN_N, 0, List.of());
        }
        ScoreWindow w = window.get();
        List<AnswerFact> matching = facts.facts(w).stream()
                .filter(f -> ScoreSummaryService.matches(filters, f.engine(), f.locale(), f.topic())).toList();
        AnswerFactRepository.Brands brands = facts.brands(w);
        Map<UUID, Map<UUID, Integer>> positions = positions(w);
        List<UUID> ids = new ArrayList<>();
        ids.add(brands.own());
        ids.addAll(brands.competitors());
        Map<UUID, ScoreReadRepository.BrandName> names = reads.brandNames(account, ids);

        List<CompetitorsView.BrandRow> rows = new ArrayList<>();
        for (UUID id : ids) {
            boolean own = id.equals(brands.own());
            ScoreReadRepository.BrandName n = names.get(id);
            rows.add(new CompetitorsView.BrandRow(id, n == null ? null : n.name(), own ? "own" : "competitor",
                    figures(matching, id, own, positions),
                    slices(matching, PromptsViewService.ENGINE_ORDER, AnswerFact::engine, id, own, positions),
                    slices(matching, LOCALE_ORDER, AnswerFact::locale, id, own, positions)));
        }
        return new CompetitorsView("ready", w.endScanId(), filters, Estimate.MIN_N, matching.size(), rows);
    }

    private static List<CompetitorsView.Slice> slices(List<AnswerFact> facts, List<String> keys,
                                                      Function<AnswerFact, String> by, UUID brand, boolean own,
                                                      Map<UUID, Map<UUID, Integer>> positions) {
        List<CompetitorsView.Slice> out = new ArrayList<>();
        for (String key : keys) {
            List<AnswerFact> part = facts.stream().filter(f -> key.equals(by.apply(f))).toList();
            if (!part.isEmpty()) {
                out.add(new CompetitorsView.Slice(key, figures(part, brand, own, positions)));
            }
        }
        return out;
    }

    static CompetitorsView.Figures figures(List<AnswerFact> facts, UUID brand, boolean own,
                                           Map<UUID, Map<UUID, Integer>> positions) {
        int mentions = 0;
        int voice = 0;
        long positionSum = 0;
        int positioned = 0;
        for (AnswerFact f : facts) {
            voice += (f.ownMentioned() ? 1 : 0) + f.competitorsMentioned().size();
            boolean named = own ? f.ownMentioned() : f.competitorsMentioned().contains(brand);
            if (!named) {
                continue;
            }
            mentions++;
            Integer p = own ? f.ownPosition() : positions.getOrDefault(f.unitId(), Map.of()).get(brand);
            if (p != null) {
                positionSum += p;
                positioned++;
            }
        }
        Double mean = positioned == 0 ? null
                : BigDecimal.valueOf((double) positionSum / positioned).setScale(1, RoundingMode.HALF_UP).doubleValue();
        return new CompetitorsView.Figures(facts.size(), mentions,
                ScoreSummaryService.estimate(Wilson.estimate(mentions, facts.size())), mean,
                ScoreSummaryService.estimate(Wilson.estimate(mentions, voice)));
    }

    /** Scan unit id → competitor brand id → its best (lowest) position in that answer, for the window. */
    private Map<UUID, Map<UUID, Integer>> positions(ScoreWindow w) {
        Map<UUID, Map<UUID, Integer>> out = new HashMap<>();
        db.sql("""
                SELECT sm.scan_unit_id, sm.brand_id, min(sm.position) AS position
                FROM scan_mention sm
                JOIN brand b ON b.id = sm.brand_id AND b.account_id = sm.account_id AND b.kind = 'competitor'
                WHERE sm.account_id = :a AND sm.scan_id = ANY(CAST(:ids AS uuid[]))
                GROUP BY sm.scan_unit_id, sm.brand_id
                """)
                .param("a", w.accountId()).param("ids", w.scanIds())
                .query((rs, i) -> out.computeIfAbsent(rs.getObject(1, UUID.class), k -> new HashMap<>())
                        .put(rs.getObject(2, UUID.class), rs.getInt(3)))
                .list();
        return out;
    }
}
