package com.geomaster.core.recommendations;

import com.geomaster.core.recommendations.CandidateInput.Answer;
import com.geomaster.core.recommendations.CandidateInput.Cited;
import com.geomaster.core.score.AnswerFact;
import com.geomaster.core.score.AnswerFactRepository;
import com.geomaster.core.score.ScoreWindow;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Reads what the candidate rules need for a window (recommendations REQ-2): the window's answers with
 * data (as the score counts them) with their mentions and citations, plus answer text for excerpts.
 * Every query filters by the window's account (NFR-05).
 */
@Repository
public class RecommendationFactsRepository {

    /** The own brand's name and the project's domain. */
    public record Own(String name, String domain) {
    }

    private final JdbcClient db;
    private final AnswerFactRepository facts;

    public RecommendationFactsRepository(JdbcClient db, AnswerFactRepository facts) {
        this.db = db;
        this.facts = facts;
    }

    public Own own(ScoreWindow w) {
        return db.sql("""
                SELECT b.name, p.domain FROM project p
                JOIN brand b ON b.project_id = p.id AND b.account_id = p.account_id AND b.kind = 'own'
                              AND b.deleted_at IS NULL
                WHERE p.id = :p AND p.account_id = :a
                """)
                .param("p", w.projectId()).param("a", w.accountId())
                .query((rs, i) -> new Own(rs.getString(1), rs.getString(2))).single();
    }

    public CandidateInput input(ScoreWindow w, Own own) {
        List<AnswerFact> rows = facts.facts(w);
        if (rows.isEmpty()) {
            return new CandidateInput(List.of(), own.domain());
        }
        UUID[] ids = rows.stream().map(AnswerFact::unitId).toArray(UUID[]::new);
        record Mention(UUID unit, UUID brand, String kind, String name, String extracted, int position,
                       String sentiment) {}
        Map<UUID, List<Mention>> mentions = new HashMap<>();
        db.sql("""
                SELECT sm.scan_unit_id, sm.brand_id, b.kind, b.name, sm.extracted_name, sm.position, sm.sentiment
                FROM scan_mention sm
                LEFT JOIN brand b ON b.id = sm.brand_id AND b.account_id = sm.account_id
                WHERE sm.account_id = :a AND sm.scan_unit_id = ANY(CAST(:ids AS uuid[]))
                ORDER BY sm.scan_unit_id, sm.position, sm.ordinal
                """)
                .param("a", w.accountId()).param("ids", ids)
                .query((rs, i) -> new Mention(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class), rs.getString(3),
                        rs.getString(4), rs.getString(5), rs.getInt(6), rs.getString(7)))
                .list().forEach(m -> mentions.computeIfAbsent(m.unit(), k -> new ArrayList<>()).add(m));
        Map<UUID, List<Cited>> citations = new HashMap<>();
        db.sql("""
                SELECT DISTINCT scan_unit_id, domain, class FROM scan_citation
                WHERE account_id = :a AND scan_unit_id = ANY(CAST(:ids AS uuid[]))
                ORDER BY scan_unit_id, domain
                """)
                .param("a", w.accountId()).param("ids", ids)
                .query((rs, i) -> Map.entry(rs.getObject(1, UUID.class), new Cited(rs.getString(2), rs.getString(3))))
                .list().forEach(e -> citations.computeIfAbsent(e.getKey(), k -> new ArrayList<>()).add(e.getValue()));

        List<Answer> answers = new ArrayList<>(rows.size());
        for (AnswerFact f : rows) {
            String sentiment = null;
            Map<UUID, Integer> positions = new LinkedHashMap<>();
            Map<UUID, String> names = new LinkedHashMap<>();
            List<String> untracked = new ArrayList<>();
            for (Mention m : mentions.getOrDefault(f.unitId(), List.of())) {
                if (m.brand() == null) {
                    untracked.add(m.extracted());
                } else if ("own".equals(m.kind())) {
                    sentiment = sentiment == null ? m.sentiment() : sentiment;
                } else {
                    positions.merge(m.brand(), m.position(), Math::min);
                    names.putIfAbsent(m.brand(), m.name());
                }
            }
            answers.add(new Answer(f.unitId(), f.promptId(), f.topic(), f.locale(), f.engine(), f.ownPosition(),
                    sentiment, positions, names, untracked, citations.getOrDefault(f.unitId(), List.of())));
        }
        return new CandidateInput(answers, own.domain());
    }

    /** Answer text of the given units, for excerpts. */
    public Map<UUID, String> answerTexts(UUID accountId, List<UUID> unitIds) {
        if (unitIds.isEmpty()) {
            return Map.of();
        }
        Map<UUID, String> out = new HashMap<>();
        db.sql("""
                SELECT u.id, c.answer_text FROM scan_unit u JOIN llm_call c ON c.id = u.llm_call_id
                WHERE u.account_id = :a AND u.id = ANY(CAST(:ids AS uuid[]))
                """)
                .param("a", accountId).param("ids", unitIds.toArray(UUID[]::new))
                .query((rs, i) -> Map.entry(rs.getObject(1, UUID.class), rs.getString(2)))
                .list().forEach(e -> out.put(e.getKey(), e.getValue() == null ? "" : e.getValue()));
        return out;
    }
}
