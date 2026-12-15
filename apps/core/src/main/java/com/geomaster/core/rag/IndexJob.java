package com.geomaster.core.rag;

import com.geomaster.core.plans.Plans;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.net.URI;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Supplier;
import java.util.stream.Collectors;

/**
 * Decides which pages to read (artifacts REQ-1, REQ-2): each client's own site weekly, and the pages the
 * engines cite most in the latest analysed scan. Both sweeps only add rows to the queue and are safe to
 * repeat. Reading finished scans, instead of being called by the analysis, keeps a failure here away
 * from scans and scores.
 */
public class IndexJob {

    private static final Logger log = LoggerFactory.getLogger(IndexJob.class);

    private final IndexRepository pages;
    private final Plans plans;
    private final RagProperties props;
    private final Supplier<SiteCrawler> crawlers;

    public IndexJob(IndexRepository pages, Plans plans, RagProperties props, Supplier<SiteCrawler> crawlers) {
        this.pages = pages;
        this.plans = plans;
        this.props = props;
        this.crawlers = crawlers;
    }

    /** List and queue the pages of up to {@code limit} sites that are due; returns how many pages were queued. */
    public int enqueueOwn(int limit) {
        int queued = 0;
        for (IndexRepository.Site s : pages.sitesDue(plans.idsAllowingArtifacts(), props.refreshDays(), limit)) {
            try {
                Set<String> urls = crawlers.get().discoverOwn(s.domain(), props.maxOwnPages()).stream()
                        .map(URI::toString).filter(IndexJob::storable).collect(Collectors.toCollection(LinkedHashSet::new));
                for (String url : urls) {
                    queued += pages.enqueue(s.accountId(), s.projectId(), url, "own", null, props.refreshDays()) ? 1 : 0;
                }
                if (urls.size() > 1) { // only the home page: the site could not be listed, so keep what we have
                    pages.deleteOwnExcept(s, urls);
                }
            } catch (RuntimeException e) {
                log.warn("Listing the site of project {} failed: {}", s.projectId(), e.toString());
            }
        }
        return queued;
    }

    /** Queue the most-cited pages of each project's latest analysed scan; returns how many pages were queued. */
    public int enqueueCited() {
        int queued = 0;
        for (IndexRepository.CitedScan s : pages.recentScans(plans.idsAllowingArtifacts(), props.refreshDays())) {
            for (String url : mostCited(pages.citedUrls(s), props.maxCitedPages())) {
                queued += pages.enqueue(s.accountId(), s.projectId(), url, "cited", s.scanId(), props.refreshDays()) ? 1 : 0;
            }
        }
        return queued;
    }

    /** The {@code max} most-cited pages, counting variants of one address together. */
    static List<String> mostCited(List<IndexRepository.CitedUrl> cited, int max) {
        Map<String, Integer> counts = new LinkedHashMap<>();
        for (IndexRepository.CitedUrl c : cited) {
            String url = canonical(c.url());
            if (url != null) {
                counts.merge(url, c.citations(), Integer::sum);
            }
        }
        return counts.entrySet().stream()
                .sorted(Map.Entry.<String, Integer>comparingByValue().reversed().thenComparing(Map.Entry.comparingByKey()))
                .limit(max).map(Map.Entry::getKey).toList();
    }

    /** Without fragment and {@code utm_*} parameters (ChatGPT adds them); null when it is not a web address. */
    static String canonical(String raw) {
        try {
            String url = raw.strip().replaceFirst("#.*$", "");
            int q = url.indexOf('?');
            if (q >= 0) {
                String query = Arrays.stream(url.substring(q + 1).split("&"))
                        .filter(p -> !p.isEmpty() && !p.toLowerCase(Locale.ROOT).startsWith("utm_")).collect(Collectors.joining("&"));
                url = url.substring(0, q) + (query.isEmpty() ? "" : "?" + query);
            }
            URI u = URI.create(url);
            String scheme = u.getScheme() == null ? "" : u.getScheme().toLowerCase(Locale.ROOT);
            return (scheme.equals("https") || scheme.equals("http")) && u.getHost() != null && storable(url) ? url : null;
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    /** Fits {@code index_page.url}. */
    private static boolean storable(String url) {
        return url.length() >= 8 && url.length() <= 2048;
    }
}
