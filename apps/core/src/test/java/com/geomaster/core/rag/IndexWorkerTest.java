package com.geomaster.core.rag;

import com.geomaster.core.jobs.JobsProperties;
import com.geomaster.core.jobs.WorkSignal;
import com.geomaster.core.budget.BudgetGuard;
import com.geomaster.core.providers.CostCalculator;
import com.geomaster.core.providers.EmbeddingProvider;
import com.geomaster.core.providers.ProviderException;
import com.geomaster.core.providers.ProvidersProperties;
import com.geomaster.core.score.ScoreTestSupport;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.io.IOException;
import java.math.BigDecimal;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.UnknownHostException;
import java.net.http.HttpClient;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Supplier;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Sweeps, queue and indexing over a real Postgres and a local site (artifacts T4; REQ-1, REQ-2, REQ-5, REQ-6). */
class IndexWorkerTest extends ScoreTestSupport {

    static final IndexWorkerProperties WORKER = new IndexWorkerProperties(null, null, null, null, null, Duration.ofSeconds(2));

    @Autowired
    IndexRepository pages;

    HttpServer server;
    String base;
    final Map<String, String[]> routes = new ConcurrentHashMap<>(); // path -> {status, body or location}
    final AtomicInteger embedCalls = new AtomicInteger();
    volatile ProviderException embedError;
    volatile BudgetGuard budget = (account, plan) -> BudgetGuard.Decision.allow();
    String model = "text-embedding-3-small";

    @BeforeEach
    void site() throws IOException {
        server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        server.createContext("/", ex -> {
            String path = ex.getRequestURI().getPath();
            String[] r = routes.getOrDefault(path, new String[] {"404", "no"});
            byte[] body = r[1].getBytes(StandardCharsets.UTF_8);
            if (r[0].startsWith("3")) {
                ex.getResponseHeaders().add("Location", r[1]);
                ex.sendResponseHeaders(Integer.parseInt(r[0]), -1);
            } else {
                ex.getResponseHeaders().add("Content-Type", path.endsWith(".xml") ? "application/xml" : "text/html");
                ex.sendResponseHeaders(Integer.parseInt(r[0]), body.length);
                ex.getResponseBody().write(body);
            }
            ex.close();
        });
        server.start();
        base = "http://127.0.0.1:" + server.getAddress().getPort();
        plan("pro");
        db.sql("UPDATE project SET domain = '127.0.0.1' WHERE id = :p").param("p", project).update();
    }

    @AfterEach
    void stop() {
        server.stop(0);
        // Other classes share the database: leave nothing for their sweeps or ours.
        db.sql("DELETE FROM index_page WHERE project_id = :p").param("p", project).update();
        plan("free");
    }

    void plan(String id) {
        db.sql("UPDATE account SET plan_id = :plan WHERE id = :a").param("plan", id).param("a", s.accountId()).update();
    }

    static String html(String text) {
        return "<html lang=\"de\"><head><title>Ride</title></head><body><h1>Kurse</h1><p>" + text + "</p></body></html>";
    }

    void page(String path, String text) {
        routes.put(path, new String[] {"200", html(text)});
    }

    void sitemap(String... paths) {
        StringBuilder b = new StringBuilder("<urlset>");
        for (String p : paths) {
            b.append("<url><loc>").append(base).append(p).append("</loc></url>");
        }
        routes.put("/sitemap.xml", new String[] {"200", b.append("</urlset>").toString()});
    }

    Supplier<SiteCrawler> crawlers() {
        HttpClient client = HttpClient.newBuilder().followRedirects(HttpClient.Redirect.NEVER).build();
        GuardedFetcher fetcher = new GuardedFetcher(client, Duration.ofSeconds(2), host -> {
            if (!host.equals("127.0.0.1")) {
                throw new UnknownHostException(host); // rows of other tests never reach the network
            }
            return InetAddress.getAllByName(host);
        }, a -> true);
        return () -> new SiteCrawler(fetcher, domain -> domain.equals("127.0.0.1") ? base : "https://" + domain);
    }

    IndexJob job() {
        return new IndexJob(pages, plans, props(), crawlers());
    }

    RagProperties props() {
        return new RagProperties(true, null, 2, null, null, null, null, model, null, EmbeddingsTest.PRICES);
    }

    IndexWorker worker() {
        EmbeddingProvider provider = new EmbeddingProvider() {
            public String model() { return model; }
            public int dimensions() { return RagProperties.COLUMN_DIMENSIONS; }
            public EmbeddingResult embed(List<String> texts, Purpose purpose) {
                embedCalls.incrementAndGet();
                if (embedError != null) {
                    throw embedError;
                }
                return new EmbeddingResult(texts.stream().map(t -> {
                    float[] v = new float[RagProperties.COLUMN_DIMENSIONS];
                    v[0] = 1f;
                    return v;
                }).toList(), model, 100, Duration.ofMillis(1));
            }
        };
        CostCalculator costs = new CostCalculator(new ProvidersProperties(new BigDecimal("0.80"), Map.of()));
        BudgetGuard guard = new BudgetGuard() {
            public Decision allowScan(UUID a, String p) { return Decision.allow(); }
            public Decision allowIndexing(UUID a) { return budget.allowScan(a, null); }
        };
        return new IndexWorker(job(), pages, crawlers(), new Chunker(300, 600), new Embeddings(provider, props(), costs, db),
                model, guard, plans, WORKER, new WorkSignal(), new JobsProperties(null));
    }

    void drain() {
        IndexWorker w = worker();
        while (w.drainOnce() > 0) { }
    }

    /** List every due site; other classes may have left projects that are due too. */
    void sweepOwn() {
        job().enqueueOwn(1000);
    }

    void aWeekLater() {
        db.sql("UPDATE index_page SET fetched_at = fetched_at - interval '8 days' WHERE project_id = :p").param("p", project).update();
    }

    Map<String, Object> row(String path) {
        return db.sql("SELECT status, reason, kind, locale, attempts, content_hash, next_attempt_at > now() AS waiting FROM index_page "
                + "WHERE project_id = :p AND url = :u").param("p", project).param("u", base + path).query().singleRow();
    }

    int pageCount() {
        return db.sql("SELECT count(*) FROM index_page WHERE project_id = :p").param("p", project).query(Integer.class).single();
    }

    List<String> chunks(String path) {
        return db.sql("SELECT c.text FROM rag_chunk c JOIN index_page i ON i.id = c.page_id WHERE i.project_id = :p AND i.url = :u "
                + "AND c.account_id = :a ORDER BY c.ord").param("p", project).param("u", base + path).param("a", s.accountId())
                .query(String.class).list();
    }

    @Test
    void indexesTheOwnSiteOnceAWeekAndPaysOnlyForChanges() {
        sitemap("/", "/kurse");
        page("/", "Willkommen bei der Schule für alle, die auf der Piste lernen wollen.");
        page("/kurse", "Die Kurse für Kinder und Erwachsene sind privat oder in der Gruppe.");
        sweepOwn();
        drain();
        assertEquals("indexed", row("/kurse").get("status"));
        assertEquals("de", row("/kurse").get("locale"));
        assertEquals(1, chunks("/kurse").size());
        assertEquals(2, embedCalls.get());
        assertEquals(2, db.sql("SELECT count(*) FROM rag_embedding_call WHERE project_id = :p AND purpose = 'index' AND page_id IS NOT NULL "
                + "AND cost_chf > 0").param("p", project).query(Integer.class).single());

        sweepOwn(); // still fresh
        drain();
        assertEquals(2, embedCalls.get());

        aWeekLater();
        page("/kurse", "Die Kurse für Kinder sind neu auch am Abend und in der Gruppe.");
        sweepOwn();
        assertEquals("pending", row("/kurse").get("status"));
        assertEquals(1, chunks("/kurse").size()); // searchable while it waits
        drain();
        assertEquals(3, embedCalls.get()); // only the changed page
        assertEquals("indexed", row("/").get("status"));
        assertTrue(chunks("/kurse").getFirst().contains("am Abend"));
        assertEquals(1, chunks("/kurse").size());
    }

    @Test
    void anotherEmbeddingModelReplacesUnchangedPages() {
        page("/", "Willkommen bei der Schule für alle, die auf der Piste lernen wollen.");
        sweepOwn();
        drain();
        aWeekLater();
        model = "text-embedding-3-large";
        sweepOwn();
        drain();
        assertEquals(2, embedCalls.get());
        assertEquals(List.of("text-embedding-3-large"), db.sql("SELECT DISTINCT embedding_model FROM rag_chunk WHERE project_id = :p")
                .param("p", project).query(String.class).list());
    }

    @Test
    void copiesAndRedirectsAreIndexedOnceAndStaySoAfterARefresh() {
        sitemap("/", "/de", "/alt");
        routes.put("/", new String[] {"302", "/de"});
        page("/de", "Die Schule für alle, die auf der Piste lernen wollen.");
        page("/alt", "Die Schule für alle, die auf der Piste lernen wollen.");
        sweepOwn();
        drain();
        assertEquals("duplicate", row("/").get("reason"));
        assertEquals("indexed", row("/de").get("status"));
        assertEquals("duplicate", row("/alt").get("reason"));
        aWeekLater();
        sitemap("/alt", "/de", "/"); // another order
        sweepOwn();
        drain();
        assertEquals("indexed", row("/de").get("status"));
        assertEquals("duplicate", row("/alt").get("reason"));
        assertEquals(1, embedCalls.get());
    }

    @Test
    void pagesTheSiteNoLongerListsAreRemoved() {
        sitemap("/", "/kurse", "/alt");
        page("/", "Willkommen bei der Schule für alle.");
        page("/kurse", "Die Kurse für Kinder und Erwachsene.");
        page("/alt", "Eine alte Seite mit der Preisliste für das Jahr.");
        sweepOwn();
        drain();
        assertEquals(3, pageCount());
        aWeekLater();
        sitemap("/", "/kurse");
        sweepOwn();
        assertEquals(2, pageCount());
        assertTrue(chunks("/alt").isEmpty());
    }

    @Test
    void queuesTheMostCitedPagesOfTheLatestAnalysedScan() {
        UUID old = scan("completed", true);
        db.sql("UPDATE scan SET analysed_at = now() - interval '1 day' WHERE id = :s").param("s", old).update();
        citation(old, unit(old, "openai", 1, "done", "ext-2"), base + "/frueher", "third_party", null);
        UUID rival = competitor("Snowboard Heroes", false);
        UUID scan = scan("completed", true);
        for (int i = 1; i <= 3; i++) {
            var u = unit(scan, "openai", i, "done", "ext-2");
            citation(scan, u, base + "/guide" + (i == 1 ? "?utm_source=openai" : i == 2 ? "#top" : ""), "third_party", null);
            citation(scan, u, "https://ride-flumserberg.ch/", "own", own);
            if (i < 3) {
                citation(scan, u, base + "/blog", "competitor", rival); // gap briefs need competitors' pages
            }
        }
        citation(scan, unit(scan, "openai", 4, "done", "ext-2"), base + "/selten", "third_party", null);
        page("/guide", "Die besten Schulen für Snowboard in der Region und was sie kosten.");
        job().enqueueCited();
        assertEquals(Set.of(base + "/guide", base + "/blog"), new HashSet<>(db.sql("SELECT url FROM index_page WHERE project_id = :p")
                .param("p", project).query(String.class).list())); // max-cited-pages = 2
        drain();
        assertEquals("cited", row("/guide").get("kind"));
        assertEquals(1, chunks("/guide").size());
        assertEquals("http_404", row("/blog").get("reason"));
        job().enqueueCited(); // read less than a week ago, the failed one too
        assertEquals(0, worker().drainOnce());
    }

    @Test
    void plansWithoutArtifactsAreNotIndexed() {
        plan("starter");
        page("/", "Willkommen bei der Schule für alle.");
        sweepOwn();
        assertEquals(0, pageCount());
        pages.enqueue(s.accountId(), project, base + "/", "own", null, 7); // queued before a downgrade
        drain();
        assertEquals("pending", row("/").get("status"));
        assertEquals(0, embedCalls.get());
    }

    @Test
    void anOutageIsRetriedAndKeepsTheOldTextWhileAGonePageLosesIt() {
        page("/", "Willkommen bei der Schule für alle.");
        sweepOwn();
        drain();
        aWeekLater();
        routes.put("/", new String[] {"503", "down"});
        sweepOwn();
        for (int attempt = 1; attempt <= 3; attempt++) {
            worker().drainOnce();
            assertEquals(attempt, ((Number) row("/").get("attempts")).intValue());
            assertEquals(attempt < 3 ? "pending" : "failed", row("/").get("status"));
            assertEquals(0, worker().drainOnce()); // waits for its backoff
            db.sql("UPDATE index_page SET next_attempt_at = now() WHERE project_id = :p").param("p", project).update();
        }
        assertEquals("http_503", row("/").get("reason"));
        assertEquals(1, chunks("/").size());

        aWeekLater();
        routes.put("/", new String[] {"410", "gone"});
        sweepOwn();
        drain();
        assertEquals("http_410", row("/").get("reason"));
        assertTrue(chunks("/").isEmpty());
    }

    @Test
    void aFailedEmbeddingIsRetriedOrEndsThePage() {
        page("/", "Willkommen bei der Schule für alle.");
        sweepOwn();
        embedError = new ProviderException("HTTP 503: down", true, null);
        drain();
        assertEquals("pending", row("/").get("status"));
        embedError = new ProviderException("HTTP 401: key", false, null);
        db.sql("UPDATE index_page SET next_attempt_at = now() WHERE project_id = :p").param("p", project).update();
        drain();
        assertEquals("failed", row("/").get("status"));
        assertEquals("embedding_failed", row("/").get("reason"));
    }

    @Test
    void thePausedBudgetDefersWithoutUsingAnAttempt() {
        page("/", "Willkommen bei der Schule für alle.");
        sweepOwn();
        budget = (a, p) -> BudgetGuard.Decision.refuse("paused");
        drain();
        assertEquals("pending", row("/").get("status"));
        assertEquals("budget_paused", row("/").get("reason"));
        assertEquals(0, ((Number) row("/").get("attempts")).intValue());
        assertEquals(true, row("/").get("waiting"));
        assertEquals(0, embedCalls.get());
    }

    @Test
    void twoWorkersNeverClaimTheSamePageAndALostLeaseCannotWrite() throws Exception {
        for (int i = 0; i < 20; i++) {
            pages.enqueue(s.accountId(), project, base + "/p" + i, "own", null, 7);
        }
        List<IndexRepository.Page> a;
        List<IndexRepository.Page> b;
        try (var pool = Executors.newVirtualThreadPerTaskExecutor()) {
            var f = pool.submit(() -> pages.claim(List.of("pro"), 12, Duration.ofMinutes(5), 3));
            var g = pool.submit(() -> pages.claim(List.of("pro"), 12, Duration.ofMinutes(5), 3));
            a = f.get();
            b = g.get();
        }
        Set<UUID> ids = new HashSet<>();
        a.forEach(p -> assertTrue(ids.add(p.id())));
        b.forEach(p -> assertTrue(ids.add(p.id())));

        IndexRepository.Page first = a.isEmpty() ? b.getFirst() : a.getFirst();
        db.sql("UPDATE index_page SET lease_until = now() - interval '1 second' WHERE id = :id").param("id", first.id()).update();
        IndexRepository.Page again = pages.claim(List.of("pro"), 20, Duration.ofMinutes(5), 3).stream()
                .filter(p -> p.id().equals(first.id())).findFirst().orElseThrow();
        assertEquals(first.attempt() + 1, again.attempt());
        assertFalse(pages.skip(first, "empty"));
        assertTrue(pages.skip(again, "empty"));
    }

    @Test
    void countsVariantsOfAnAddressTogetherAndDropsWhatIsNotAWebPage() {
        var cited = List.of(new IndexRepository.CitedUrl("https://b.ch/x?a=1&utm_source=openai", 2),
                new IndexRepository.CitedUrl("https://a.ch/", 3), new IndexRepository.CitedUrl("https://b.ch/x?a=1#y", 2),
                new IndexRepository.CitedUrl("mailto:hello@a.ch", 9), new IndexRepository.CitedUrl("https://bad host/", 9));
        assertEquals(List.of("https://b.ch/x?a=1", "https://a.ch/"), IndexJob.mostCited(cited, 5));
    }
}
