package com.geomaster.core.rag;

import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.http.HttpClient;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Discovery, robots.txt and the fetch guard against a local server (artifacts REQ-1..REQ-3). */
class SiteCrawlerTest {

    HttpServer server;
    String base;
    final Map<String, String[]> routes = new HashMap<>(); // path -> {status, content type, body}

    @BeforeEach
    void start() throws IOException {
        server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        server.createContext("/", ex -> {
            String[] r = routes.getOrDefault(ex.getRequestURI().getPath(), new String[] {"404", "text/plain", "no"});
            if (r[0].startsWith("3")) {
                ex.getResponseHeaders().add("Location", r[2]);
                ex.sendResponseHeaders(Integer.parseInt(r[0]), -1);
            } else {
                byte[] body = r[2].getBytes(StandardCharsets.UTF_8);
                ex.getResponseHeaders().add("Content-Type", r[1]);
                ex.sendResponseHeaders(Integer.parseInt(r[0]), body.length);
                ex.getResponseBody().write(body);
            }
            ex.close();
        });
        server.start();
        base = "http://127.0.0.1:" + server.getAddress().getPort();
    }

    @AfterEach
    void stop() {
        server.stop(0);
    }

    private void route(String path, String status, String type, String body) {
        routes.put(path, new String[] {status, type, body});
    }

    private SiteCrawler crawler(boolean trustLoopback) {
        HttpClient client = HttpClient.newBuilder().followRedirects(HttpClient.Redirect.NEVER).build();
        GuardedFetcher f = new GuardedFetcher(client, Duration.ofSeconds(2), InetAddress::getAllByName,
                a -> trustLoopback);
        return new SiteCrawler(f, domain -> base);
    }

    @Test
    void discoversSitemapIndexEntriesThenHomeLinksOnTheDomainOnly() {
        route("/robots.txt", "200", "text/plain", "User-agent: *\nDisallow: /intern\nSitemap: " + base + "/index.xml\n");
        route("/index.xml", "200", "application/xml",
                "<sitemapindex><sitemap><loc>" + base + "/pages.xml</loc></sitemap></sitemapindex>");
        route("/pages.xml", "200", "application/xml", "<urlset><url><loc>" + base + "/kurse</loc></url>"
                + "<url><loc>" + base + "/preise.pdf</loc></url><url><loc>https://other.ch/x</loc></url></urlset>");
        route("/", "200", "text/html", "<html><body><a href=\"/team#top\">Team</a><a href='https://evil.ch/'>x</a>"
                + "<a href=\"/kurse\">again</a></body></html>");

        List<URI> found = crawler(true).discoverOwn("127.0.0.1", 10);

        assertEquals(List.of(URI.create(base + "/"), URI.create(base + "/kurse"), URI.create(base + "/team")), found);
    }

    @Test
    void capsTheNumberOfPages() {
        route("/robots.txt", "404", "text/plain", "");
        route("/sitemap.xml", "200", "application/xml",
                "<urlset><loc>" + base + "/a</loc><loc>" + base + "/b</loc><loc>" + base + "/c</loc></urlset>");
        assertEquals(2, crawler(true).discoverOwn("127.0.0.1", 2).size());
    }

    @Test
    void honoursRobotsIncludingAfterARedirect() {
        route("/robots.txt", "200", "text/plain", "User-agent: GEOMASTER-rag\nDisallow: /intern\n");
        route("/intern/a", "200", "text/html", "<p>secret</p>");
        route("/go", "302", "", "/intern/a");
        route("/ok", "200", "text/html; charset=utf-8", "<p>public</p>");
        SiteCrawler c = crawler(true);

        assertEquals("robots_disallowed", c.fetch(URI.create(base + "/intern/a"), "127.0.0.1").reason());
        assertEquals("robots_disallowed", c.fetch(URI.create(base + "/go"), "127.0.0.1").reason());
        SiteCrawler.Fetched ok = c.fetch(URI.create(base + "/ok"), "127.0.0.1");
        assertTrue(ok.ok());
        assertEquals("<p>public</p>", ok.html());
    }

    @Test
    void serverErrorOnRobotsDisallowsEverything() {
        route("/robots.txt", "503", "text/plain", "busy");
        route("/ok", "200", "text/html", "<p>public</p>");
        assertEquals("robots_unavailable", crawler(true).fetch(URI.create(base + "/ok"), "127.0.0.1").reason());
    }

    @Test
    void rejectsWrongTypesOtherHostsAndNonPublicAddresses() {
        route("/robots.txt", "404", "text/plain", "");
        route("/file", "200", "application/pdf", "%PDF");
        route("/away", "302", "", "http://169.254.169.254/latest/meta-data");
        SiteCrawler c = crawler(true);

        assertEquals("wrong_type", c.fetch(URI.create(base + "/file"), "127.0.0.1").reason());
        assertEquals("not_allowed", c.fetch(URI.create(base + "/away"), "127.0.0.1").reason());

        route("/ok", "200", "text/html", "<p>public</p>");
        SiteCrawler.Fetched blocked = crawler(false).fetch(URI.create(base + "/ok"), "127.0.0.1");
        assertFalse(blocked.ok()); // loopback is not public: robots unreachable, then disallowed
    }

    @Test
    void citedPagesStayOnTheirOwnHost() {
        route("/robots.txt", "404", "text/plain", "");
        route("/article", "200", "text/html", "<p>cited</p>");
        route("/jump", "302", "", "https://elsewhere.example/");
        SiteCrawler c = crawler(true);

        assertTrue(c.fetchCited(URI.create(base + "/article")).ok());
        assertEquals("not_allowed", c.fetchCited(URI.create(base + "/jump")).reason());
    }

    @Test
    void aBodyThatStallsEndsWithTheTimeout() {
        server.createContext("/stall", ex -> {
            ex.getResponseHeaders().add("Content-Type", "text/html");
            ex.sendResponseHeaders(200, 1000);
            ex.getResponseBody().write("<html>".getBytes(StandardCharsets.UTF_8));
            ex.getResponseBody().flush(); // and never the rest
        });
        SiteCrawler.Fetched f = org.junit.jupiter.api.Assertions.assertTimeoutPreemptively(Duration.ofSeconds(10),
                () -> crawler(true).fetch(URI.create(base + "/stall"), "127.0.0.1"));
        assertEquals("io_error", f.reason());
    }
}
