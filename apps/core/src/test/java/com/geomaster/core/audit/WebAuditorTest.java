package com.geomaster.core.audit;

import com.geomaster.core.rag.GuardedFetcher;
import org.junit.jupiter.api.Test;

import java.net.URI;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/** What the auditor fetches and how failures come back (web-audit T2, REQ-3, REQ-4, REQ-11). */
class WebAuditorTest {

    static final class FakeSite implements WebAuditor.Fetch {
        final Map<String, GuardedFetcher.Result> pages = new HashMap<>();
        final List<String> requested = new ArrayList<>();
        final List<Boolean> wwwAllowed = new ArrayList<>();
        final List<Boolean> otherAllowed = new ArrayList<>();

        FakeSite page(String path, int status, String type, String body) {
            URI uri = URI.create("https://www.ride.ch" + path);
            pages.put(path, status / 100 == 2 ? new GuardedFetcher.Result(true, uri, status, type, body, null)
                    : new GuardedFetcher.Result(false, uri, status, "", "", "http_" + status));
            return this;
        }

        @Override
        public GuardedFetcher.Result get(URI uri, java.util.function.Predicate<String> hostAllowed, int maxBytes) {
            requested.add(uri.getPath());
            wwwAllowed.add(hostAllowed.test("ride.ch") && hostAllowed.test("www.ride.ch") && hostAllowed.test("en.ride.ch"));
            otherAllowed.add(hostAllowed.test("evil.ch") || hostAllowed.test("ride.ch.evil.ch"));
            return pages.getOrDefault(uri.getPath(),
                    new GuardedFetcher.Result(false, uri, 404, "", "", "http_404"));
        }
    }

    private static final String HOME = "<html><body><p>" + "Snowboard Kurs ".repeat(80) + "</p></body></html>";

    @Test
    void readsFourUrlsOnTheProjectDomainOnly() {
        FakeSite site = new FakeSite().page("/", 200, "text/html", HOME);
        WebAuditor.Outcome o = new WebAuditor(site).audit("www.ride.ch", List.of("de"));
        assertThat(o.result()).isNotNull();
        assertThat(site.requested).containsExactly("/robots.txt", "/", "/llms.txt", "/sitemap.xml");
        assertThat(site.wwwAllowed).containsOnly(true);
        assertThat(site.otherAllowed).containsOnly(false);
    }

    @Test
    void aSitemapInRobotsSavesTheSitemapRequest() {
        FakeSite site = new FakeSite()
                .page("/robots.txt", 200, "text/plain", "User-agent: *\nAllow: /\nSitemap: https://www.ride.ch/s.xml\n")
                .page("/", 200, "text/html", HOME);
        AuditResult r = new WebAuditor(site).audit("www.ride.ch", List.of("de")).result();
        assertThat(site.requested).containsExactly("/robots.txt", "/", "/llms.txt");
        assertThat(r.checks().stream().filter(c -> c.id().equals("sitemap")).findFirst().orElseThrow().outcome())
                .isEqualTo(AuditResult.Outcome.PASS);
    }

    @Test
    void anUnreachableHomeFailsTheAuditAndOnlyServerErrorsRetry() {
        WebAuditor.Outcome notFound = new WebAuditor(new FakeSite()).audit("ride.ch", List.of("de"));
        assertThat(notFound.result()).isNull();
        assertThat(notFound.failure()).isEqualTo("home_http_404");
        assertThat(notFound.retryable()).isFalse();

        FakeSite down = new FakeSite().page("/", 503, "", "");
        WebAuditor.Outcome o = new WebAuditor(down).audit("ride.ch", List.of("de"));
        assertThat(o.failure()).isEqualTo("home_http_503");
        assertThat(o.retryable()).isTrue();
        assertThat(down.requested).containsExactly("/robots.txt", "/");
    }
}
