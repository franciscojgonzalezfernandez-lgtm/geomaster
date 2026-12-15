package com.geomaster.core.rag;

import com.geomaster.core.providers.EmbeddingProvider;
import org.springframework.jdbc.core.simple.JdbcClient;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Picks the chunks an artifact is written from (artifacts REQ-7, REQ-20; ADR-0008): a vector ranking and
 * a full-text ranking in the artifact's language, each the top {@value #CANDIDATES} of the project,
 * fused with Reciprocal Rank Fusion (k = {@value #RRF_K}), cut to {@code maxChunks} with at least
 * {@value #MIN_OWN} chunks of the client's own site when the project has any.
 *
 * <p>When the project has no own chunks in that language and {@code crossLanguageFallback} is on, the
 * ranking is vector-only across every language: the T2 eval showed full text then matches only
 * third-party pages in the query language and pushes the client's own facts out (design, REQ-8 result).
 *
 * <p>Every query filters by account and project. The vector side scans the project's chunks exactly
 * instead of using the shared HNSW index, which applies the project filter after the index scan and can
 * return nothing for a small project in a large table; a project holds a few hundred chunks at most.
 */
public class HybridRetriever {

    static final int CANDIDATES = 30;
    static final int RRF_K = 60;
    static final int MIN_OWN = 2;

    /** One chunk handed to the generator, with the page it came from (REQ-16 sources). */
    public record RetrievedChunk(UUID id, UUID pageId, String url, String kind, String locale, String heading,
                                 String text, double score) {
        public boolean own() {
            return "own".equals(kind);
        }
    }

    /** {@code crossLanguage} is true when the fallback ran because the language had no own chunks. */
    public record Retrieval(List<RetrievedChunk> chunks, boolean crossLanguage) {}

    private static final Set<String> LOCALES = Set.of("en", "de", "fr", "es");
    private static final Map<String, String> TEXT_SEARCH = Map.of("en", "english", "de", "german", "fr", "french",
            "es", "spanish");

    private static final String COLUMNS = """
            c.id, c.page_id, i.url, i.kind, c.locale, c.heading, c.text
              FROM rag_chunk c JOIN index_page i ON i.id = c.page_id AND i.account_id = c.account_id
             WHERE c.account_id = :account AND c.project_id = :project
            """;

    private final Embeddings embeddings;
    private final JdbcClient db;
    private final String embeddingModel;
    private final int maxChunks;
    private final boolean crossLanguageFallback;

    public HybridRetriever(Embeddings embeddings, JdbcClient db, String embeddingModel, int maxChunks,
                           boolean crossLanguageFallback) {
        this.embeddings = embeddings;
        this.db = db;
        this.embeddingModel = embeddingModel;
        this.maxChunks = maxChunks;
        this.crossLanguageFallback = crossLanguageFallback;
    }

    /**
     * Chunks for {@code query} in {@code locale}. Embeds the query once (recorded, REQ-6); a provider
     * failure propagates to the caller.
     */
    public Retrieval retrieve(UUID accountId, UUID projectId, String locale, String query) {
        if (!LOCALES.contains(locale)) {
            throw new IllegalArgumentException("unsupported locale " + locale);
        }
        if (query == null || query.isBlank()) {
            throw new IllegalArgumentException("empty query");
        }
        boolean crossLanguage = crossLanguageFallback && !hasOwn(accountId, projectId, locale);
        String vector = IndexRepository.vector(embeddings.embed(accountId, projectId, null, List.of(query),
                EmbeddingProvider.Purpose.QUERY).vectors().getFirst());

        List<RetrievedChunk> byVector = vectorRank(accountId, projectId, crossLanguage ? null : locale, vector, null, CANDIDATES);
        List<List<RetrievedChunk>> rankings = crossLanguage ? List.of(byVector)
                : List.of(byVector, textRank(accountId, projectId, locale, query));
        List<RetrievedChunk> fused = fuse(rankings);

        List<RetrievedChunk> picked = new ArrayList<>(fused.subList(0, Math.min(maxChunks, fused.size())));
        long own = picked.stream().filter(RetrievedChunk::own).count();
        if (own < MIN_OWN) {
            List<RetrievedChunk> extra = new ArrayList<>(fused.subList(picked.size(), fused.size()).stream()
                    .filter(RetrievedChunk::own).toList());
            if (own + extra.size() < MIN_OWN) { // own chunks may sit outside both candidate lists
                Set<UUID> seen = new HashSet<>();
                fused.forEach(c -> seen.add(c.id()));
                vectorRank(accountId, projectId, crossLanguage ? null : locale, vector, "own", MIN_OWN + CANDIDATES).stream()
                        .filter(c -> !seen.contains(c.id())).forEach(extra::add);
            }
            for (RetrievedChunk c : extra) {
                if (own >= MIN_OWN) {
                    break;
                }
                if (picked.size() >= maxChunks) {
                    picked.remove(lastCited(picked)); // never fewer than maxChunks while candidates last
                }
                picked.add(c);
                own++;
            }
        }
        return new Retrieval(List.copyOf(picked), crossLanguage);
    }

    private static int lastCited(List<RetrievedChunk> picked) {
        for (int i = picked.size() - 1; i >= 0; i--) {
            if (!picked.get(i).own()) {
                return i;
            }
        }
        throw new IllegalStateException("no cited chunk to replace"); // unreachable: own < MIN_OWN <= maxChunks
    }

    private boolean hasOwn(UUID accountId, UUID projectId, String locale) {
        return db.sql("""
                SELECT EXISTS (SELECT 1 FROM rag_chunk c JOIN index_page i ON i.id = c.page_id AND i.account_id = c.account_id
                                WHERE c.account_id = :account AND c.project_id = :project AND c.locale = :locale
                                  AND i.kind = 'own' AND c.embedding_model = :model)
                """).param("account", accountId).param("project", projectId).param("locale", locale)
                .param("model", embeddingModel).query(Boolean.class).single();
    }

    /** Cosine distance, best first; {@code + 0} keeps the planner off the shared HNSW index (see class doc). */
    private List<RetrievedChunk> vectorRank(UUID accountId, UUID projectId, String locale, String vector, String kind, int limit) {
        return db.sql("SELECT " + COLUMNS + """
                   AND c.embedding_model = :model
                   AND (CAST(:locale AS text) IS NULL OR c.locale = :locale)
                   AND (CAST(:kind AS text) IS NULL OR i.kind = :kind)
                 ORDER BY (c.embedding <=> CAST(:vector AS vector)) + 0, c.id
                 LIMIT :limit
                """).param("account", accountId).param("project", projectId).param("model", embeddingModel)
                .param("locale", locale).param("kind", kind).param("vector", vector).param("limit", limit)
                .query(HybridRetriever::row).list();
    }

    /** Any query word, stemmed in the language, ranked by cover density. */
    private List<RetrievedChunk> textRank(UUID accountId, UUID projectId, String locale, String query) {
        return db.sql("""
                WITH q AS (SELECT replace(plainto_tsquery(CAST(:config AS regconfig), :query)::text, ' & ', ' | ')::tsquery AS query)
                SELECT c.id, c.page_id, i.url, i.kind, c.locale, c.heading, c.text
                  FROM q, rag_chunk c JOIN index_page i ON i.id = c.page_id AND i.account_id = c.account_id
                 WHERE c.account_id = :account AND c.project_id = :project AND c.locale = :locale
                   AND c.tsv @@ q.query
                 ORDER BY ts_rank_cd(c.tsv, q.query) DESC, c.id
                 LIMIT :limit
                """).param("account", accountId).param("project", projectId).param("locale", locale)
                .param("config", TEXT_SEARCH.get(locale)).param("query", query).param("limit", CANDIDATES)
                .query(HybridRetriever::row).list();
    }

    private static RetrievedChunk row(ResultSet rs, int i) throws SQLException {
        return new RetrievedChunk(rs.getObject("id", UUID.class), rs.getObject("page_id", UUID.class), rs.getString("url"),
                rs.getString("kind"), rs.getString("locale"), rs.getString("heading"), rs.getString("text"), 0);
    }

    /** Reciprocal Rank Fusion: score = Σ 1 / (k + rank); ties by id so the order is stable. */
    static List<RetrievedChunk> fuse(List<List<RetrievedChunk>> rankings) {
        Map<UUID, RetrievedChunk> chunks = new LinkedHashMap<>();
        Map<UUID, Double> score = new HashMap<>();
        for (List<RetrievedChunk> ranking : rankings) {
            for (int r = 0; r < ranking.size(); r++) {
                RetrievedChunk c = ranking.get(r);
                chunks.putIfAbsent(c.id(), c);
                score.merge(c.id(), 1.0 / (RRF_K + r + 1), Double::sum);
            }
        }
        return chunks.values().stream()
                .map(c -> new RetrievedChunk(c.id(), c.pageId(), c.url(), c.kind(), c.locale(), c.heading(), c.text(),
                        score.get(c.id())))
                .sorted(Comparator.comparingDouble(RetrievedChunk::score).reversed().thenComparing(RetrievedChunk::id))
                .toList();
    }
}
