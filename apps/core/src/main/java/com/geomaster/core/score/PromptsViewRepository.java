package com.geomaster.core.score;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * The per-answer facts the Prompts view needs beyond {@link AnswerFact} (dashboard T4): the brand each
 * answer names first and the sentiment of its own-brand mention, plus the prompts' current text. One
 * query each for the whole window (no N+1); every query filters by the window's account (NFR-05).
 */
@Repository
public class PromptsViewRepository {

    /** The brand at the lowest position of one answer; {@code brandId} null when untracked. */
    public record FirstBrand(UUID brandId, String name, String kind) {
    }

    private final JdbcClient db;

    public PromptsViewRepository(JdbcClient db) {
        this.db = db;
    }

    /** Scan unit id → the brand it names first, for every unit of {@code scanIds} that names one. */
    public Map<UUID, FirstBrand> firstBrands(UUID accountId, UUID[] scanIds) {
        Map<UUID, FirstBrand> out = new HashMap<>();
        db.sql("""
                SELECT DISTINCT ON (sm.scan_unit_id) sm.scan_unit_id, sm.brand_id,
                       coalesce(b.name, sm.extracted_name) AS name, coalesce(b.kind, 'untracked') AS kind
                FROM scan_mention sm
                LEFT JOIN brand b ON b.id = sm.brand_id AND b.account_id = sm.account_id
                WHERE sm.account_id = :a AND sm.scan_id = ANY(CAST(:ids AS uuid[]))
                ORDER BY sm.scan_unit_id, sm.position, sm.ordinal
                """)
                .param("a", accountId).param("ids", scanIds)
                .query((rs, i) -> out.put(rs.getObject("scan_unit_id", UUID.class), new FirstBrand(
                        rs.getObject("brand_id", UUID.class), rs.getString("name"), rs.getString("kind"))))
                .list();
        return out;
    }

    /** Scan unit id → sentiment of its own-brand mention, for every unit of the window that names the own brand. */
    public Map<UUID, String> ownSentiments(ScoreWindow w) {
        Map<UUID, String> out = new HashMap<>();
        db.sql("""
                SELECT sm.scan_unit_id, sm.sentiment
                FROM scan_mention sm
                JOIN brand b ON b.id = sm.brand_id AND b.account_id = sm.account_id AND b.kind = 'own'
                WHERE sm.account_id = :a AND sm.scan_id = ANY(CAST(:ids AS uuid[]))
                """)
                .param("a", w.accountId()).param("ids", w.scanIds())
                .query((rs, i) -> out.put(rs.getObject(1, UUID.class), rs.getString(2)))
                .list();
        return out;
    }

    /** Prompt id → its current text, deleted prompts included (the window may still hold their answers). */
    public Map<UUID, String> promptTexts(UUID accountId, Collection<UUID> promptIds) {
        Map<UUID, String> out = new HashMap<>();
        if (promptIds.isEmpty()) {
            return out;
        }
        db.sql("""
                SELECT p.id, v.text FROM prompt p
                JOIN prompt_version v ON v.prompt_id = p.id AND v.version = p.current_version
                WHERE p.account_id = :a AND p.id = ANY(CAST(:ids AS uuid[]))
                """)
                .param("a", accountId).param("ids", List.copyOf(promptIds).toArray(UUID[]::new))
                .query((rs, i) -> out.put(rs.getObject(1, UUID.class), rs.getString(2)))
                .list();
        return out;
    }
}
