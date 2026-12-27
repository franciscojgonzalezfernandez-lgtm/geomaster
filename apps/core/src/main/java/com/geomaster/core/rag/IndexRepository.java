package com.geomaster.core.rag;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.util.Collection;
import java.util.List;
import java.util.UUID;

/**
 * The index queue ({@code index_page}) and its chunks (artifacts REQ-1, REQ-2, REQ-5; ADR-0004). Sweeps
 * and claims run across accounts, limited to active projects whose plan allows artifacts; every write
 * carries the row's {@code account_id}. A claimed page is {@code pending} with a lease; its
 * {@code attempts} value is the claim's token, so a worker that lost its lease cannot write.
 */
@Repository
public class IndexRepository {

    public record Site(UUID accountId, UUID projectId, String domain) {}

    public record CitedScan(UUID accountId, UUID projectId, UUID scanId) {}

    public record CitedUrl(String url, int citations) {}

    public record Page(UUID id, UUID accountId, UUID projectId, String domain, String url, String kind,
                       String contentHash, int attempt) {}

    private final JdbcClient db;

    public IndexRepository(JdbcClient db) {
        this.db = db;
    }

    /**
     * Projects whose own site was never read, or was last read more than {@code refreshDays} ago (REQ-1), in
     * random order so that sites that cannot be listed never hold back the rest.
     */
    public List<Site> sitesDue(Collection<String> planIds, int refreshDays, int limit) {
        if (planIds.isEmpty()) {
            return List.of();
        }
        return db.sql("""
                SELECT p.account_id, p.id AS project_id, p.domain
                  FROM project p JOIN account a ON a.id = p.account_id
                 WHERE p.status = 'active' AND a.plan_id IN (:plans)
                   AND NOT EXISTS (SELECT 1 FROM index_page i
                                    WHERE i.project_id = p.id AND i.account_id = p.account_id AND i.kind = 'own'
                                      AND (i.status = 'pending' OR i.fetched_at > now() - make_interval(days => :days)))
                 ORDER BY random() LIMIT :limit
                """).param("plans", planIds).param("days", refreshDays).param("limit", limit).query(Site.class).list();
    }

    /** The newest analysed scan of each project, while it is younger than {@code refreshDays} (REQ-2). */
    public List<CitedScan> recentScans(Collection<String> planIds, int refreshDays) {
        if (planIds.isEmpty()) {
            return List.of();
        }
        return db.sql("""
                SELECT DISTINCT ON (s.project_id) s.account_id, s.project_id, s.id AS scan_id
                  FROM scan s JOIN project p ON p.id = s.project_id AND p.account_id = s.account_id
                  JOIN account a ON a.id = s.account_id
                 WHERE p.status = 'active' AND a.plan_id IN (:plans)
                   AND s.scope = 'full' AND s.analysed_at > now() - make_interval(days => :days)
                 ORDER BY s.project_id, s.analysed_at DESC, s.id
                """).param("plans", planIds).param("days", refreshDays).query(CitedScan.class).list();
    }

    /** URLs outside the client's own site cited in a scan, by number of answers. */
    public List<CitedUrl> citedUrls(CitedScan s) {
        return db.sql("""
                SELECT url, count(*)::int AS citations FROM scan_citation
                 WHERE scan_id = :scan AND account_id = :account AND class <> 'own'
                 GROUP BY url ORDER BY count(*) DESC, url
                """).param("scan", s.scanId()).param("account", s.accountId()).query(CitedUrl.class).list();
    }

    /**
     * Queue a page unless it is already waiting or was read within {@code refreshDays}. Its chunks stay
     * searchable until the new ones replace them.
     */
    public boolean enqueue(UUID accountId, UUID projectId, String url, String kind, UUID sourceScanId, int refreshDays) {
        return db.sql("""
                INSERT INTO index_page AS i (account_id, project_id, url, kind, source_scan_id)
                VALUES (:account, :project, :url, :kind, :scan)
                ON CONFLICT (project_id, url) DO UPDATE
                   SET status = 'pending', reason = NULL, attempts = 0, next_attempt_at = now(), lease_until = NULL,
                       source_scan_id = coalesce(excluded.source_scan_id, i.source_scan_id), updated_at = now()
                 WHERE i.account_id = excluded.account_id AND i.status <> 'pending'
                   AND (i.fetched_at IS NULL OR i.fetched_at <= now() - make_interval(days => :days))
                """).param("account", accountId).param("project", projectId).param("url", url).param("kind", kind)
                .param("scan", sourceScanId).param("days", refreshDays).update() > 0;
    }

    /** Drop own pages the site no longer lists; their chunks go with them. */
    public int deleteOwnExcept(Site s, Collection<String> urls) {
        return db.sql("""
                DELETE FROM index_page WHERE project_id = :project AND account_id = :account AND kind = 'own' AND url NOT IN (:urls)
                """).param("project", s.projectId()).param("account", s.accountId()).param("urls", urls).update();
    }

    /** Claim up to {@code limit} due pages; a page whose last allowed attempt never finished fails first. */
    @Transactional
    public List<Page> claim(Collection<String> planIds, int limit, Duration lease, int maxAttempts) {
        db.sql("""
                UPDATE index_page SET status = 'failed', reason = 'max_attempts', lease_until = NULL, fetched_at = now(), updated_at = now()
                 WHERE id IN (SELECT id FROM index_page WHERE status = 'pending' AND attempts >= :max AND lease_until < now()
                              FOR UPDATE SKIP LOCKED)
                """).param("max", maxAttempts).update();
        if (planIds.isEmpty()) {
            return List.of();
        }
        return db.sql("""
                UPDATE index_page i
                   SET attempts = i.attempts + 1, lease_until = now() + make_interval(secs => :lease), updated_at = now()
                  FROM (SELECT q.id, p.domain
                          FROM index_page q JOIN project p ON p.id = q.project_id AND p.account_id = q.account_id
                          JOIN account a ON a.id = q.account_id
                         WHERE q.status = 'pending' AND q.next_attempt_at <= now()
                           AND (q.lease_until IS NULL OR q.lease_until < now())
                           AND p.status = 'active' AND a.plan_id IN (:plans)
                         ORDER BY q.next_attempt_at, q.created_at, q.id LIMIT :limit
                         FOR UPDATE OF q SKIP LOCKED) due
                 WHERE i.id = due.id
                RETURNING i.id, i.account_id, i.project_id, due.domain, i.url, i.kind, i.content_hash, i.attempts AS attempt
                """).param("lease", lease.toSeconds()).param("plans", planIds).param("limit", limit).query(Page.class).list();
    }

    /** The stored chunks come from this exact content and model, so nothing has to be embedded (REQ-5). */
    public boolean hasChunks(Page p, String embeddingModel) {
        return db.sql("""
                SELECT count(*) > 0 AND bool_and(embedding_model = :model) FROM rag_chunk
                 WHERE page_id = :page AND account_id = :account
                """).param("model", embeddingModel).param("page", p.id()).param("account", p.accountId())
                .query(Boolean.class).single();
    }

    /**
     * Another page of the project already holds this content, or is the page this one redirects to. A skipped
     * copy has no hash, so the same page keeps the content at every refresh, whatever the order.
     */
    public boolean isDuplicate(Page p, String contentHash, String finalUrl) {
        return db.sql("""
                SELECT EXISTS (SELECT 1 FROM index_page
                                WHERE project_id = :project AND account_id = :account AND id <> :page
                                  AND (content_hash = :hash
                                       OR (url = :final AND :final <> :url AND status IN ('pending', 'indexed'))))
                """).param("project", p.projectId()).param("account", p.accountId()).param("page", p.id())
                .param("hash", contentHash).param("final", finalUrl).param("url", p.url()).query(Boolean.class).single();
    }

    /** Unchanged content: only the date moves. */
    public boolean markUnchanged(Page p) {
        return finish(p, "indexed", null, null, null);
    }

    /**
     * Replace the page's chunks in one transaction; false when the lease was lost. Writers of one project
     * take turns, so two copies of the same page cannot both be stored.
     */
    @Transactional
    public boolean store(Page p, Chunker.ChunkedPage page, String finalUrl, List<float[]> vectors, String embeddingModel) {
        db.sql("SELECT pg_advisory_xact_lock(hashtextextended(:p, 0))").param("p", "rag:" + p.projectId())
                .query((rs, i) -> 1).list();
        if (isDuplicate(p, page.contentHash(), finalUrl)) {
            return skip(p, "duplicate");
        }
        if (!finish(p, "indexed", null, page.contentHash(), page.locale())) {
            return false;
        }
        deleteChunks(p);
        for (int i = 0; i < page.chunks().size(); i++) {
            Chunker.Chunk c = page.chunks().get(i);
            db.sql("""
                    INSERT INTO rag_chunk (account_id, project_id, page_id, locale, ord, heading, text, token_count, embedding, embedding_model)
                    VALUES (:account, :project, :page, :locale, :ord, :heading, :text, :tokens, CAST(:embedding AS vector), :model)
                    """).param("account", p.accountId()).param("project", p.projectId()).param("page", p.id())
                    .param("locale", page.locale()).param("ord", c.ord()).param("heading", c.heading()).param("text", c.text())
                    .param("tokens", c.tokens()).param("embedding", vector(vectors.get(i))).param("model", embeddingModel).update();
        }
        return true;
    }

    /** Not indexable: its chunks are removed and the content hash cleared, so it is read in full next time. */
    @Transactional
    public boolean skip(Page p, String reason) {
        return drop(p, "skipped", reason);
    }

    /** The page is gone or closed: failed, without chunks. */
    @Transactional
    public boolean failAndDrop(Page p, String reason) {
        return drop(p, "failed", reason);
    }

    /** Failed for now: earlier chunks stay until the next refresh. */
    public boolean fail(Page p, String reason) {
        return finish(p, "failed", reason, null, null);
    }

    public boolean retryLater(Page p, String reason, Duration delay) {
        return release(p, reason, delay, p.attempt());
    }

    /** Put a claimed page back without using up an attempt (budget guard). */
    public boolean defer(Page p, String reason, Duration delay) {
        return release(p, reason, delay, p.attempt() - 1);
    }

    private boolean release(Page p, String reason, Duration delay, int attempts) {
        return db.sql("""
                UPDATE index_page SET attempts = :attempts, reason = :reason, lease_until = NULL,
                       next_attempt_at = now() + make_interval(secs => :delay), updated_at = now()
                 WHERE id = :id AND account_id = :account AND status = 'pending' AND attempts = :attempt AND lease_until IS NOT NULL
                """).param("attempts", attempts).param("reason", reason).param("delay", delay.toSeconds())
                .param("id", p.id()).param("account", p.accountId()).param("attempt", p.attempt()).update() > 0;
    }

    private boolean drop(Page p, String status, String reason) {
        if (!finish(p, status, reason, null, null)) {
            return false;
        }
        db.sql("UPDATE index_page SET content_hash = NULL WHERE id = :id AND account_id = :account")
                .param("id", p.id()).param("account", p.accountId()).update();
        deleteChunks(p);
        return true;
    }

    private boolean finish(Page p, String status, String reason, String contentHash, String locale) {
        return db.sql("""
                UPDATE index_page SET status = :status, reason = :reason, content_hash = coalesce(:hash, content_hash),
                       locale = coalesce(:locale, locale), lease_until = NULL, fetched_at = now(), updated_at = now()
                 WHERE id = :id AND account_id = :account AND status = 'pending' AND attempts = :attempt AND lease_until IS NOT NULL
                """).param("status", status).param("reason", reason).param("hash", contentHash).param("locale", locale)
                .param("id", p.id()).param("account", p.accountId()).param("attempt", p.attempt()).update() > 0;
    }

    private void deleteChunks(Page p) {
        db.sql("DELETE FROM rag_chunk WHERE page_id = :page AND account_id = :account")
                .param("page", p.id()).param("account", p.accountId()).update();
    }

    /** pgvector text form. */
    static String vector(float[] v) {
        StringBuilder s = new StringBuilder("[");
        for (int i = 0; i < v.length; i++) {
            s.append(i == 0 ? "" : ",").append(v[i]);
        }
        return s.append(']').toString();
    }
}
