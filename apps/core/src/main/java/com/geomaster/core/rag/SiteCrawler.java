package com.geomaster.core.rag;

import java.net.URI;
import java.util.ArrayDeque;
import java.util.Collections;
import java.util.Deque;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Finds and fetches pages for the RAG index (artifacts REQ-1..REQ-3). Own site: the URLs in its
 * sitemaps (from {@code robots.txt} and {@code /sitemap.xml}, nested indexes followed) and then the
 * links on its home page, on the project's domain and subdomains only. Cited pages: the URL itself,
 * on its own host. Every fetch goes through {@link GuardedFetcher} and honours {@code robots.txt}
 * for {@value RobotsTxt#PRODUCT}. One instance per crawl run: robots files are cached by host.
 */
public class SiteCrawler {

    static final int MAX_HTML_BYTES = 2_000_000;
    static final int MAX_SITEMAP_BYTES = 5_000_000;
    static final int MAX_SITEMAPS = 5;

    private static final Pattern LOC = Pattern.compile("<loc>\\s*(.*?)\\s*</loc>", Pattern.CASE_INSENSITIVE | Pattern.DOTALL);
    private static final Pattern HREF = Pattern.compile("<a\\b[^>]*?\\bhref\\s*=\\s*[\"']([^\"'#]+)", Pattern.CASE_INSENSITIVE);
    private static final Pattern NOT_HTML = Pattern.compile(
            ".*\\.(pdf|jpe?g|png|gif|webp|svg|avif|mp4|mp3|zip|docx?|xlsx?|pptx?|ics|xml|json|css|js)$");

    /** {@code ok} = HTML fetched; {@code reason} otherwise ({@code robots_disallowed},
     * {@code robots_unavailable} when robots.txt could not be read, or a fetcher reason). */
    public record Fetched(boolean ok, URI url, String html, String reason) {}

    private final GuardedFetcher fetcher;
    private final Function<String, String> originOf;
    private final Map<String, RobotsTxt> robots = new HashMap<>();
    private final Set<RobotsTxt> unavailable = Collections.newSetFromMap(new IdentityHashMap<>());

    public SiteCrawler(GuardedFetcher fetcher) {
        this(fetcher, domain -> "https://" + domain);
    }

    /** {@code originOf} maps a project domain to its origin; tests point it at a local server. */
    SiteCrawler(GuardedFetcher fetcher, Function<String, String> originOf) {
        this.fetcher = fetcher;
        this.originOf = originOf;
    }

    /** Up to {@code max} distinct HTML URLs of {@code domain}'s own site, sitemap entries first. */
    public List<URI> discoverOwn(String domain, int max) {
        Set<URI> found = new LinkedHashSet<>();
        URI home = URI.create(originOf.apply(domain) + "/");
        found.add(home);
        Deque<String> sitemaps = new ArrayDeque<>(robotsFor(home).sitemaps());
        sitemaps.add(originOf.apply(domain) + "/sitemap.xml");
        Set<String> seen = new LinkedHashSet<>();
        while (!sitemaps.isEmpty() && seen.size() < MAX_SITEMAPS && found.size() < max) {
            String next = sitemaps.poll();
            if (!seen.add(next)) {
                continue;
            }
            URI sitemap = parse(next, home);
            if (sitemap == null) {
                continue;
            }
            GuardedFetcher.Result r = fetcher.fetch(sitemap, h -> GuardedFetcher.onDomain(h, domain),
                    t -> t.isEmpty() || t.contains("xml") || t.contains("text/plain"), MAX_SITEMAP_BYTES);
            if (!r.ok()) {
                continue;
            }
            boolean index = r.body().contains("<sitemapindex");
            Matcher m = LOC.matcher(r.body());
            while (m.find() && found.size() < max) {
                String loc = m.group(1).replace("&amp;", "&");
                if (index) {
                    sitemaps.add(loc);
                } else {
                    addPage(found, loc, home, domain);
                }
            }
        }
        if (found.size() < max) {
            Fetched page = fetch(home, domain);
            if (page.ok()) {
                Matcher m = HREF.matcher(page.html());
                while (m.find() && found.size() < max) {
                    addPage(found, m.group(1), page.url(), domain);
                }
            }
        }
        return List.copyOf(found).subList(0, Math.min(found.size(), max));
    }

    /** The HTML of {@code url}, allowed only on {@code domain} (or its subdomains) and by its robots.txt. */
    public Fetched fetch(URI url, String domain) {
        if (!robotsFor(url).allows(pathAndQuery(url))) {
            return new Fetched(false, url, "", refusal(url));
        }
        GuardedFetcher.Result r = fetcher.fetch(url, h -> GuardedFetcher.onDomain(h, domain),
                t -> t.isEmpty() || t.contains("text/html") || t.contains("application/xhtml"), MAX_HTML_BYTES);
        if (r.ok() && !robotsFor(r.finalUri()).allows(pathAndQuery(r.finalUri()))) {
            return new Fetched(false, r.finalUri(), "", refusal(r.finalUri())); // redirected into a disallowed path
        }
        return new Fetched(r.ok(), r.finalUri(), r.body(), r.reason());
    }

    /** A cited third-party page, allowed only on its own host. */
    public Fetched fetchCited(URI url) {
        String host = url.getHost() == null ? "" : url.getHost().toLowerCase(Locale.ROOT);
        return host.isEmpty() ? new Fetched(false, url, "", "not_allowed") : fetch(url, host);
    }

    RobotsTxt robotsFor(URI url) {
        String host = url.getHost() == null ? "" : url.getHost().toLowerCase(Locale.ROOT);
        String authority = url.getRawAuthority() == null ? host : url.getRawAuthority().toLowerCase(Locale.ROOT);
        return robots.computeIfAbsent(url.getScheme() + "://" + authority, origin -> {
            GuardedFetcher.Result r = fetcher.fetch(URI.create(origin + "/robots.txt"), h -> h.equals(host),
                    t -> true, 500_000);
            if (r.ok()) {
                return RobotsTxt.parse(r.body());
            }
            if (r.status() >= 400 && r.status() < 500) {
                return RobotsTxt.allowAll();
            }
            RobotsTxt closed = RobotsTxt.disallowAll();
            unavailable.add(closed);
            return closed;
        });
    }

    /** A site that is down is not a site that refuses us: the first is worth another try. */
    private String refusal(URI url) {
        return unavailable.contains(robotsFor(url)) ? "robots_unavailable" : "robots_disallowed";
    }

    private void addPage(Set<URI> found, String href, URI base, String domain) {
        URI uri = parse(href, base);
        if (uri == null || uri.getHost() == null) {
            return;
        }
        String host = uri.getHost().toLowerCase(Locale.ROOT);
        String scheme = uri.getScheme() == null ? "" : uri.getScheme().toLowerCase(Locale.ROOT);
        String path = uri.getPath() == null ? "" : uri.getPath().toLowerCase(Locale.ROOT);
        if ((scheme.equals("https") || scheme.equals("http")) && GuardedFetcher.onDomain(host, domain)
                && !NOT_HTML.matcher(path).matches()) {
            found.add(uri);
        }
    }

    /** Absolute, fragment-free URI, or null when {@code href} does not parse. */
    static URI parse(String href, URI base) {
        try {
            URI u = base.resolve(href.strip().replace(" ", "%20"));
            return new URI(u.getScheme(), u.getAuthority(), u.getPath() == null || u.getPath().isEmpty() ? "/" : u.getPath(),
                    u.getQuery(), null);
        } catch (Exception e) {
            return null;
        }
    }

    static String pathAndQuery(URI url) {
        String path = url.getRawPath() == null || url.getRawPath().isEmpty() ? "/" : url.getRawPath();
        return url.getRawQuery() == null ? path : path + "?" + url.getRawQuery();
    }
}
