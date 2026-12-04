package com.geomaster.core.score;

import com.geomaster.core.accounts.AccountRepository;
import com.geomaster.core.api.NotFoundException;
import com.geomaster.core.tenant.TenantContext;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * The Cited pages view (dashboard REQ-6, REQ-8) over the same window and filters as
 * {@link ScoreSummaryService}: only answers with data count, so the totals agree with the authority
 * axis. A domain's class is the strongest class among its citations (own, then competitor).
 */
@Service
public class CitationsViewService {

    static final Set<String> CLASSES = Set.of("own", "competitor", "third_party");
    static final int TOP_DOMAINS = 50;
    static final int TOP_URLS = 10;

    private final AccountRepository accounts;
    private final ScoreReadRepository reads;
    private final WindowLoader windows;
    private final AnswerFactRepository facts;
    private final JdbcClient db;

    public CitationsViewService(AccountRepository accounts, ScoreReadRepository reads, WindowLoader windows,
                                AnswerFactRepository facts, JdbcClient db) {
        this.accounts = accounts;
        this.reads = reads;
        this.windows = windows;
        this.facts = facts;
        this.db = db;
    }

    private record Row(UUID unitId, String url, String domain, String cls, UUID brandId) {
    }

    private static final class Domain {
        String cls = "third_party";
        UUID brandId;
        final Set<UUID> units = new HashSet<>();
        final Set<String> engines = new HashSet<>();
        final Map<String, Set<UUID>> urls = new HashMap<>();
    }

    public CitationsView view(UUID projectId, String engine, String locale, String topic, String citationClass) {
        UUID account = TenantContext.accountId();
        accounts.findForMember(account, TenantContext.userId()).orElseThrow(() -> new NotFoundException("account"));
        var score = new ScoreSummaryView.Filters(
                ScoreSummaryService.check("engine", engine, ScoreSummaryService.ENGINES),
                ScoreSummaryService.check("locale", locale, ScoreSummaryService.LOCALES),
                ScoreSummaryService.check("topic", topic, ScoreSummaryService.TOPICS));
        var filters = new CitationsView.CitationFilters(score.engine(), score.locale(), score.topic(),
                ScoreSummaryService.check("class", citationClass, CLASSES));
        if (!reads.projectInAccount(account, projectId)) {
            throw new NotFoundException("project");
        }
        var window = windows.latestAnalysedScan(account, projectId).flatMap(end -> windows.endingAt(account, end));
        if (window.isEmpty()) {
            String state = reads.scanActive(account, projectId) ? "scanning" : "no_data";
            return new CitationsView(state, null, filters, 0, 0, List.of());
        }
        ScoreWindow w = window.get();
        Map<UUID, String> engineOf = new HashMap<>();
        for (AnswerFact f : facts.facts(w)) {
            if (ScoreSummaryService.matches(score, f.engine(), f.locale(), f.topic())) {
                engineOf.put(f.unitId(), f.engine());
            }
        }

        Map<String, Domain> domains = new HashMap<>();
        Set<UUID> citing = new HashSet<>();
        for (Row r : rows(w)) {
            String eng = engineOf.get(r.unitId());
            if (eng == null) {
                continue;
            }
            citing.add(r.unitId());
            if (filters.citationClass() != null && !filters.citationClass().equals(r.cls())) {
                continue;
            }
            Domain d = domains.computeIfAbsent(r.domain(), k -> new Domain());
            if (rank(r.cls()) < rank(d.cls)) {
                d.cls = r.cls();
                d.brandId = r.brandId();
            }
            d.units.add(r.unitId());
            d.engines.add(eng);
            d.urls.computeIfAbsent(r.url(), k -> new HashSet<>()).add(r.unitId());
        }

        List<CitationsView.DomainRow> out = domains.entrySet().stream()
                .sorted(Comparator.comparingInt((Map.Entry<String, Domain> e) -> -e.getValue().units.size())
                        .thenComparing(Map.Entry::getKey))
                .limit(TOP_DOMAINS)
                .map(e -> new CitationsView.DomainRow(e.getKey(), e.getValue().cls, e.getValue().brandId,
                        e.getValue().units.size(),
                        PromptsViewService.ENGINE_ORDER.stream().filter(e.getValue().engines::contains).toList(),
                        urls(e.getValue().urls)))
                .toList();
        return new CitationsView("ready", w.endScanId(), filters, engineOf.size(), citing.size(), out);
    }

    private static List<CitationsView.UrlRow> urls(Map<String, Set<UUID>> urls) {
        List<CitationsView.UrlRow> out = new ArrayList<>();
        urls.forEach((u, units) -> out.add(new CitationsView.UrlRow(u, units.size())));
        out.sort(Comparator.comparingInt((CitationsView.UrlRow u) -> -u.answers()).thenComparing(CitationsView.UrlRow::url));
        return out.size() > TOP_URLS ? out.subList(0, TOP_URLS) : out;
    }

    private static int rank(String cls) {
        return switch (cls) {
            case "own" -> 0;
            case "competitor" -> 1;
            default -> 2;
        };
    }

    private List<Row> rows(ScoreWindow w) {
        return db.sql("""
                SELECT scan_unit_id, url, domain, class, brand_id FROM scan_citation
                WHERE account_id = :a AND scan_id = ANY(CAST(:ids AS uuid[]))
                """)
                .param("a", w.accountId()).param("ids", w.scanIds())
                .query((rs, i) -> new Row(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3),
                        rs.getString(4), rs.getObject(5, UUID.class)))
                .list();
    }
}
