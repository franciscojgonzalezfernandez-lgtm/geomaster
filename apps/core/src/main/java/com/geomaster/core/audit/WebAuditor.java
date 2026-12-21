package com.geomaster.core.audit;

import com.geomaster.core.rag.GuardedFetcher;
import com.geomaster.core.rag.RobotsTxt;

import java.net.URI;
import java.util.List;
import java.util.Locale;
import java.util.function.Predicate;

/**
 * Fetches what the checks need from a project's own site (web-audit REQ-3, REQ-11): {@code /robots.txt},
 * the home page, {@code /llms.txt} and, only when {@code robots.txt} lists no sitemap, {@code /sitemap.xml}.
 * At most four requests, all through {@link GuardedFetcher} and only to the project's domain (with or
 * without {@code www.}) and its subdomains. No JavaScript is run.
 */
public final class WebAuditor {

    static final int HTML_MAX_BYTES = 512 * 1024;
    static final int TEXT_MAX_BYTES = 64 * 1024;

    /** One guarded GET; {@link GuardedFetcher#fetch} in production. */
    @FunctionalInterface
    public interface Fetch {
        GuardedFetcher.Result get(URI uri, Predicate<String> hostAllowed, int maxBytes);
    }

    /** {@code result} when the home page was read; otherwise {@code failure} is a stable reason such as {@code home_http_404}. */
    public record Outcome(AuditResult result, String failure, boolean retryable) {
        static Outcome done(AuditResult r) {
            return new Outcome(r, null, false);
        }

        static Outcome failed(String reason, boolean retryable) {
            return new Outcome(null, reason, retryable);
        }
    }

    private final Fetch fetch;

    public WebAuditor(Fetch fetch) {
        this.fetch = fetch;
    }

    public static WebAuditor http(GuardedFetcher fetcher) {
        return new WebAuditor((uri, host, max) -> fetcher.fetch(uri, host, type -> true, max));
    }

    public Outcome audit(String domain, List<String> locales) {
        String host = domain.toLowerCase(Locale.ROOT);
        String base = host.startsWith("www.") ? host.substring(4) : host;
        Predicate<String> onSite = h -> GuardedFetcher.onDomain(h, base);
        String origin = "https://" + host;

        AuditInput.Fetched robots = get(origin + "/robots.txt", onSite, TEXT_MAX_BYTES);
        GuardedFetcher.Result homeResult = fetch.get(URI.create(origin + "/"), onSite, HTML_MAX_BYTES);
        if (!homeResult.ok()) {
            String reason = homeResult.reason() == null ? "http_" + homeResult.status() : homeResult.reason();
            return Outcome.failed("home_" + reason, retryable(reason));
        }
        AuditInput.Fetched home = fetched(homeResult);
        AuditInput.Fetched llms = get(origin + "/llms.txt", onSite, TEXT_MAX_BYTES);
        boolean robotsListsSitemap = robots.ok() && !RobotsTxt.parse(robots.body(), "*").sitemaps().isEmpty();
        AuditInput.Fetched sitemap = robotsListsSitemap ? null : get(origin + "/sitemap.xml", onSite, TEXT_MAX_BYTES);
        return Outcome.done(AuditChecks.evaluate(new AuditInput(robots, home, llms, sitemap, locales)));
    }

    private AuditInput.Fetched get(String url, Predicate<String> onSite, int max) {
        return fetched(fetch.get(URI.create(url), onSite, max));
    }

    /** A failed result keeps its HTTP status (404 robots = allowed); body and type only for 2xx. */
    private static AuditInput.Fetched fetched(GuardedFetcher.Result r) {
        if (r.ok()) {
            return new AuditInput.Fetched(r.status(), r.contentType(), r.body());
        }
        return new AuditInput.Fetched(r.status(), "", "");
    }

    static boolean retryable(String reason) {
        return reason.equals("io_error") || reason.equals("http_429") || reason.equals("http_408")
                || reason.startsWith("http_5");
    }
}
