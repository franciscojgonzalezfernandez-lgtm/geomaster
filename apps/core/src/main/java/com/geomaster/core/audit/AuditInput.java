package com.geomaster.core.audit;

import java.util.List;

/**
 * What the auditor fetched from the project's site (web-audit design). A {@link Fetched} with status 0
 * means the request failed before an HTTP answer (unreachable, not allowed, timeout).
 *
 * @param robots  {@code /robots.txt}
 * @param home    the home page after redirects
 * @param llmsTxt {@code /llms.txt}
 * @param sitemap {@code /sitemap.xml}, or {@code null} when not fetched because {@code robots.txt} lists one
 * @param locales the project's measured languages ({@code en}, {@code de}, …)
 */
public record AuditInput(Fetched robots, Fetched home, Fetched llmsTxt, Fetched sitemap, List<String> locales) {

    public record Fetched(int status, String contentType, String body) {

        public static Fetched failed() {
            return new Fetched(0, "", "");
        }

        public boolean ok() {
            return status / 100 == 2;
        }
    }
}
