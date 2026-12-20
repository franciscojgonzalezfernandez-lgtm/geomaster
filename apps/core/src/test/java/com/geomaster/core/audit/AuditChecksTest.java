package com.geomaster.core.audit;

import com.geomaster.core.audit.AuditInput.Fetched;
import com.geomaster.core.audit.AuditResult.Check;
import com.geomaster.core.audit.AuditResult.Outcome;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** The six checks and the weighted score (web-audit T1, REQ-1, REQ-2). */
class AuditChecksTest {

    private static final String WORDS = "Snowboardkurse in Flumserberg für Kinder und Erwachsene. ".repeat(25); // 175 words

    private static final String GOOD_HOME = """
            <!doctype html><html lang="de"><head>
            <title>Ride Flumserberg</title>
            <link rel="alternate" hreflang="de" href="https://ride.ch/de/">
            <link rel="alternate" hreflang="en-GB" href="https://ride.ch/en/">
            <link hreflang="x-default" rel="alternate" href="https://ride.ch/">
            <script type="application/ld+json">{"@context":"https://schema.org","@graph":[
              {"@type":"WebSite","name":"Ride"},{"@type":["LocalBusiness","SportsActivityLocation"],"name":"Ride"}]}</script>
            </head><body><main><h1>Ride Flumserberg</h1><p>%s</p></main>
            <script>window.x = "lots of words that do not count because they live in a script tag";</script>
            </body></html>
            """.formatted(WORDS);

    private static Fetched ok(String type, String body) {
        return new Fetched(200, type, body);
    }

    private static AuditInput input(Fetched robots, Fetched home, Fetched llms, Fetched sitemap, List<String> locales) {
        return new AuditInput(robots, home, llms, sitemap, locales);
    }

    private static Check check(AuditResult r, String id) {
        return r.checks().stream().filter(c -> c.id().equals(id)).findFirst().orElseThrow();
    }

    @Test
    void aWellPreparedSiteScores100() {
        AuditResult r = AuditChecks.evaluate(input(
                ok("text/plain", "User-agent: *\nAllow: /\nSitemap: https://ride.ch/sitemap.xml\n"),
                ok("text/html; charset=utf-8", GOOD_HOME),
                ok("text/plain; charset=utf-8", "# Ride Flumserberg\n> Snowboard school\n"),
                null, List.of("de", "en")));
        assertThat(r.version()).isEqualTo("audit-1");
        assertThat(r.checks()).extracting(Check::id).containsExactly(
                "ai_bots", "llms_txt", "structured_data", "sitemap", "content_without_js", "hreflang");
        assertThat(r.checks()).allMatch(c -> c.outcome() == Outcome.PASS);
        assertThat(r.score()).isEqualTo(100.0);
        assertThat(check(r, "structured_data").evidence().get("types"))
                .isEqualTo(List.of("LocalBusiness", "SportsActivityLocation", "WebSite"));
    }

    @Test
    void blockingSomeAiBotsIsPartialAndListsThem() {
        String robots = """
                User-agent: GPTBot
                Disallow: /

                User-agent: Google-Extended
                User-agent: ClaudeBot
                Disallow: /

                User-agent: *
                Allow: /
                """;
        Check c = AuditChecks.aiBots(ok("text/plain", robots));
        assertThat(c.outcome()).isEqualTo(Outcome.PARTIAL);
        assertThat(c.fraction()).isEqualTo(4.0 / 7);
        assertThat(c.evidence().get("blocked")).isEqualTo(List.of("GPTBot", "Google-Extended", "ClaudeBot"));
    }

    @Test
    void robotsFileStatusFollowsRfc9309() {
        assertThat(AuditChecks.aiBots(new Fetched(404, "text/html", "")).outcome()).isEqualTo(Outcome.PASS);
        assertThat(AuditChecks.aiBots(new Fetched(503, "text/html", "")).outcome()).isEqualTo(Outcome.FAIL);
        assertThat(AuditChecks.aiBots(Fetched.failed()).outcome()).isEqualTo(Outcome.FAIL);
        assertThat(AuditChecks.aiBots(ok("text/plain", "User-agent: *\nDisallow: /\n")).outcome()).isEqualTo(Outcome.FAIL);
    }

    @Test
    void llmsTxtMustBeANonEmptyTextFileNotAnHtmlFallback() {
        assertThat(AuditChecks.llmsTxt(ok("text/markdown", "# Site")).outcome()).isEqualTo(Outcome.PASS);
        assertThat(AuditChecks.llmsTxt(new Fetched(404, "text/html", "")).outcome()).isEqualTo(Outcome.FAIL);
        Check spa = AuditChecks.llmsTxt(ok("text/html", "<!DOCTYPE html><html><body>app</body></html>"));
        assertThat(spa.outcome()).isEqualTo(Outcome.FAIL);
        assertThat(spa.evidence().get("problem")).isEqualTo("html_page");
        assertThat(AuditChecks.llmsTxt(ok("text/plain", "  \n")).evidence().get("problem")).isEqualTo("empty");
    }

    @Test
    void structuredDataWithoutAnIdentityTypeIsPartialAndInvalidJsonDoesNotCount() {
        Check breadcrumb = AuditChecks.structuredData(ok("text/html",
                "<script type=\"application/ld+json\">{\"@type\":\"BreadcrumbList\"}</script>"));
        assertThat(breadcrumb.outcome()).isEqualTo(Outcome.PARTIAL);
        assertThat(breadcrumb.fraction()).isEqualTo(0.5);

        Check broken = AuditChecks.structuredData(ok("text/html",
                "<script type='application/ld+json'>{\"@type\": \"Organization\",}}</script>"));
        assertThat(broken.outcome()).isEqualTo(Outcome.FAIL);
        assertThat(broken.evidence().get("invalid")).isEqualTo(1);

        assertThat(AuditChecks.structuredData(ok("text/html", "<p>none</p>")).outcome()).isEqualTo(Outcome.FAIL);
    }

    @Test
    void sitemapFromRobotsOrSitemapXml() {
        AuditResult viaXml = AuditChecks.evaluate(input(new Fetched(404, "", ""), ok("text/html", GOOD_HOME),
                Fetched.failed(), ok("application/xml", "<urlset/>"), List.of("de")));
        assertThat(check(viaXml, "sitemap").outcome()).isEqualTo(Outcome.PASS);
        assertThat(check(viaXml, "sitemap").evidence().get("source")).isEqualTo("sitemap_xml");

        AuditResult none = AuditChecks.evaluate(input(new Fetched(404, "", ""), ok("text/html", GOOD_HOME),
                Fetched.failed(), ok("text/html", "<html>soft 404</html>"), List.of("de")));
        assertThat(check(none, "sitemap").outcome()).isEqualTo(Outcome.FAIL);
    }

    @Test
    void aJavaScriptShellHasNoVisibleContent() {
        String shell = "<html><head><title>App</title></head><body><div id=\"root\"></div>"
                + "<script src=\"/app.js\"></script><noscript>Please enable JavaScript to run this app.</noscript></body></html>";
        Check c = AuditChecks.contentWithoutJs(ok("text/html", shell));
        assertThat(c.outcome()).isEqualTo(Outcome.FAIL);
        assertThat(c.evidence().get("words")).isEqualTo(0);

        Check thin = AuditChecks.contentWithoutJs(ok("text/html", "<p>" + "Wort ".repeat(90) + "</p>"));
        assertThat(thin.outcome()).isEqualTo(Outcome.PARTIAL);
        assertThat(thin.fraction()).isEqualTo(0.6);
    }

    @Test
    void visibleWordsIgnoreMarkupEntitiesAndNumbers() {
        assertThat(AuditChecks.visibleWords("<p>Schöne&nbsp;Pisten &amp; 42 Kurse</p><!-- hidden words here -->")).isEqualTo(3);
    }

    @Test
    void hreflangIsNotApplicableForOneLanguageAndListsMissingOnes() {
        Check one = AuditChecks.hreflang(ok("text/html", "<p>x</p>"), List.of("de"));
        assertThat(one.outcome()).isEqualTo(Outcome.NOT_APPLICABLE);

        Check partial = AuditChecks.hreflang(ok("text/html", GOOD_HOME), List.of("de", "en", "fr", "es"));
        assertThat(partial.outcome()).isEqualTo(Outcome.PARTIAL);
        assertThat(partial.evidence().get("missing")).isEqualTo(List.of("fr", "es"));
        assertThat(partial.evidence().get("found")).isEqualTo(List.of("de", "en"));
    }

    @Test
    void scoreIsTheWeightedMeanOfApplicableChecks() {
        // Everything fails except ai_bots (404 robots = allowed, 25) and hreflang (not applicable).
        AuditResult r = AuditChecks.evaluate(input(new Fetched(404, "", ""), ok("text/html", "<div id=root></div>"),
                Fetched.failed(), Fetched.failed(), List.of("de")));
        assertThat(r.score()).isEqualTo(Math.round(1000.0 * 25 / 90) / 10.0); // 27.8
    }
}
