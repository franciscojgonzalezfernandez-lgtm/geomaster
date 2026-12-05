package com.geomaster.core.rag;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** RFC 9309 rules for the RAG crawler (artifacts REQ-3). */
class RobotsTxtTest {

    @Test
    void ourGroupWinsOverTheStarGroup() {
        RobotsTxt r = RobotsTxt.parse("""
                User-agent: *
                Disallow: /

                User-agent: GEOMASTER-rag
                Disallow: /private
                """);
        assertTrue(r.allows("/kurse"));
        assertFalse(r.allows("/private/x"));
    }

    @Test
    void starGroupAppliesWhenWeAreNotNamed() {
        RobotsTxt r = RobotsTxt.parse("""
                User-agent: GPTBot
                User-agent: *
                Disallow: /admin
                Disallow: /*.pdf$
                """);
        assertFalse(r.allows("/admin/login"));
        assertFalse(r.allows("/files/prices.pdf"));
        assertTrue(r.allows("/files/prices.pdf?v=2"));
        assertTrue(r.allows("/"));
    }

    @Test
    void longestRuleWinsAndAllowWinsATie() {
        RobotsTxt r = RobotsTxt.parse("""
                User-agent: *
                Disallow: /shop
                Allow: /shop/info
                Disallow: /same
                Allow: /same
                """);
        assertFalse(r.allows("/shop/cart"));
        assertTrue(r.allows("/shop/info/faq"));
        assertTrue(r.allows("/same"));
    }

    @Test
    void emptyDisallowCommentsAndSitemaps() {
        RobotsTxt r = RobotsTxt.parse("""
                # comment
                User-agent: * # all
                Disallow:
                Sitemap: https://ride-flumserberg.ch/sitemap_index.xml
                """);
        assertTrue(r.allows("/anything"));
        assertEquals(List.of("https://ride-flumserberg.ch/sitemap_index.xml"), r.sitemaps());
    }

    @Test
    void unavailableAndUnreachableDefaults() {
        assertTrue(RobotsTxt.allowAll().allows("/x"));
        assertFalse(RobotsTxt.disallowAll().allows("/"));
    }
}
