package com.geomaster.core.rag;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import tools.jackson.databind.json.JsonMapper;

import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Builds the chunk corpus of the retrieval eval (artifacts T2, REQ-8) with the production crawler and
 * chunker: the own site of rideflumserberg.ch (up to {@code maxOwnPages}) and the third-party pages in
 * {@code cited-urls-v1.txt}. Free (no model calls) but live, so it runs only with
 * {@code COLLECT_RAG_PAGES=1}. Chunk ids are stable ({@code <page slug>#<ord>}) so the labels in
 * {@code queries-v1.jsonl} survive a rebuild as long as the pages do not change.
 */
class RetrievalDatasetBuilder {

    static final Path DIR = Path.of("src/eval/resources/rag");
    static final Path CHUNKS = DIR.resolve("chunks-v1.jsonl");
    static final Path CITED = DIR.resolve("cited-urls-v1.txt");
    static final String DOMAIN = "rideflumserberg.ch";
    static final JsonMapper JSON = JsonMapper.builder().build();

    @Test
    @EnabledIfEnvironmentVariable(named = "COLLECT_RAG_PAGES", matches = "1")
    void collectPages() throws Exception {
        SiteCrawler crawler = new SiteCrawler(GuardedFetcher.http(Duration.ofSeconds(15)));
        Chunker chunker = new Chunker(300, 600);
        List<String> lines = new ArrayList<>();
        java.util.Set<URI> seen = new java.util.HashSet<>(); // "/" and "/en" can land on the same page
        int pages = 0;
        for (URI url : crawler.discoverOwn(DOMAIN, 40)) {
            SiteCrawler.Fetched page = crawler.fetch(url, DOMAIN);
            if (!page.ok() || seen.add(page.url())) {
                pages += write(lines, chunker, url, "own", page);
            }
        }
        for (String line : Files.readAllLines(CITED)) {
            if (!line.isBlank() && !line.startsWith("#")) {
                URI url = URI.create(line.strip());
                pages += write(lines, chunker, url, "cited", crawler.fetchCited(url));
            }
        }
        Files.write(CHUNKS, lines, StandardCharsets.UTF_8);
        System.out.println(pages + " pages, " + lines.size() + " chunks → " + CHUNKS);
    }

    private static int write(List<String> lines, Chunker chunker, URI url, String kind, SiteCrawler.Fetched page) {
        if (!page.ok()) {
            System.out.println("skip " + url + ": " + page.reason());
            return 0;
        }
        Chunker.ChunkedPage chunked = chunker.chunk(page.html());
        if (chunked.locale() == null) {
            System.out.println("skip " + url + ": no locale");
            return 0;
        }
        String slug = (page.url().getHost() + page.url().getPath()).replaceAll("[^a-zA-Z0-9]+", "-").replaceAll("-$", "");
        for (Chunker.Chunk c : chunked.chunks()) {
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("id", slug + "#" + c.ord());
            row.put("url", page.url().toString());
            row.put("kind", kind);
            row.put("locale", chunked.locale());
            row.put("heading", c.heading());
            row.put("text", c.text());
            lines.add(JSON.writeValueAsString(row));
        }
        return 1;
    }
}
