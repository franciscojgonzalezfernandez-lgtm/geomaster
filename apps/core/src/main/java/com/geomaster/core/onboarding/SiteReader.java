package com.geomaster.core.onboarding;

import java.io.IOException;
import java.io.InputStream;
import java.net.Inet6Address;
import java.net.InetAddress;
import java.net.URI;
import java.net.UnknownHostException;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Locale;
import java.util.function.Predicate;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Reads the visible text of a project's home page for the onboarding agent (onboarding-agent REQ-6,
 * REQ-10). Guarded against SSRF: only http(s), only the project's own domain and its subdomains,
 * only public addresses, at most {@value #MAX_REDIRECTS} redirects, a timeout and a size cap. Any
 * failure returns {@link Page#unread()}: suggestions then rely on the domain and location alone.
 * Not final so tests can stand in for the network.
 */
public class SiteReader {

    static final int MAX_REDIRECTS = 3;
    static final int MAX_BYTES = 1_000_000;
    static final int MAX_TEXT = 8_000;
    static final String USER_AGENT = "GEOMASTER-onboarding/1.0 (+https://geo-masterizer.com)";

    private static final Pattern HIDDEN = Pattern.compile(
            "<(script|style|noscript|svg|template|iframe)\\b[^>]*>.*?</\\1\\s*>", Pattern.CASE_INSENSITIVE | Pattern.DOTALL);
    private static final Pattern COMMENT = Pattern.compile("<!--.*?-->", Pattern.DOTALL);
    private static final Pattern TITLE = Pattern.compile("<title\\b[^>]*>(.*?)</title\\s*>", Pattern.CASE_INSENSITIVE | Pattern.DOTALL);
    private static final Pattern DESCRIPTION = Pattern.compile(
            "<meta\\b[^>]*name\\s*=\\s*[\"']description[\"'][^>]*content\\s*=\\s*[\"']([^\"']*)[\"']", Pattern.CASE_INSENSITIVE);
    private static final Pattern TAG = Pattern.compile("<[^>]*>");
    private static final Pattern NUMERIC_ENTITY = Pattern.compile("&#(x?)([0-9a-fA-F]{1,6});");
    private static final Pattern SPACE = Pattern.compile("\\s+");

    /** {@code read = false} means the page could not be read; {@code text} is then empty. */
    public record Page(boolean read, String text) {
        static Page unread() {
            return new Page(false, "");
        }
    }

    /** Resolves a host to its addresses (DNS in production). */
    @FunctionalInterface
    interface Resolver {
        InetAddress[] resolve(String host) throws UnknownHostException;
    }

    private final HttpClient client;
    private final Duration timeout;
    private final Resolver resolver;
    private final Predicate<InetAddress> allowedAddress;

    SiteReader(HttpClient client, Duration timeout, Resolver resolver, Predicate<InetAddress> allowedAddress) {
        this.client = client;
        this.timeout = timeout;
        this.resolver = resolver;
        this.allowedAddress = allowedAddress;
    }

    public static SiteReader http(Duration timeout) {
        HttpClient client = HttpClient.newBuilder()
                .followRedirects(HttpClient.Redirect.NEVER) // followed by hand, each hop checked
                .connectTimeout(timeout)
                .build();
        return new SiteReader(client, timeout, InetAddress::getAllByName, SiteReader::isPublic);
    }

    /** The home page of {@code domain} (already normalised by {@code DomainNames}). */
    public Page read(String domain) {
        Page page = fetch(URI.create("https://" + domain + "/"), domain);
        return page.read() ? page : fetch(URI.create("http://" + domain + "/"), domain);
    }

    Page fetch(URI start, String domain) {
        URI uri = start;
        try {
            for (int hop = 0; hop <= MAX_REDIRECTS; hop++) {
                if (!allowed(uri, domain)) {
                    return Page.unread();
                }
                HttpRequest request = HttpRequest.newBuilder(uri).timeout(timeout)
                        .header("User-Agent", USER_AGENT)
                        .header("Accept", "text/html,application/xhtml+xml")
                        .GET().build();
                HttpResponse<InputStream> response = client.send(request, HttpResponse.BodyHandlers.ofInputStream());
                try (InputStream body = response.body()) {
                    int status = response.statusCode();
                    if (status / 100 == 3) {
                        var location = response.headers().firstValue("location");
                        if (location.isEmpty()) {
                            return Page.unread();
                        }
                        uri = uri.resolve(location.get());
                        continue;
                    }
                    String type = response.headers().firstValue("content-type").orElse("").toLowerCase(Locale.ROOT);
                    if (status / 100 != 2 || !(type.contains("html") || type.isEmpty())) {
                        return Page.unread();
                    }
                    String html = new String(body.readNBytes(MAX_BYTES), StandardCharsets.UTF_8);
                    String text = visibleText(html);
                    return text.isEmpty() ? Page.unread() : new Page(true, text);
                }
            }
            return Page.unread(); // too many redirects
        } catch (IOException | IllegalArgumentException e) {
            return Page.unread();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return Page.unread();
        }
    }

    /** http(s) only, the project's domain or a subdomain of it, and every address public. */
    boolean allowed(URI uri, String domain) {
        String scheme = uri.getScheme() == null ? "" : uri.getScheme().toLowerCase(Locale.ROOT);
        String host = uri.getHost() == null ? "" : uri.getHost().toLowerCase(Locale.ROOT);
        if (!(scheme.equals("https") || scheme.equals("http")) || uri.getUserInfo() != null
                || !(host.equals(domain) || host.endsWith("." + domain))) {
            return false;
        }
        try {
            InetAddress[] addresses = resolver.resolve(host);
            if (addresses.length == 0) {
                return false;
            }
            for (InetAddress a : addresses) {
                if (!allowedAddress.test(a)) {
                    return false;
                }
            }
            return true;
        } catch (UnknownHostException e) {
            return false;
        }
    }

    /** Public, routable address: not loopback, private, link-local (cloud metadata), CGNAT or reserved. Reused by the RAG crawler. */
    public static boolean isPublic(InetAddress a) {
        if (a.isAnyLocalAddress() || a.isLoopbackAddress() || a.isLinkLocalAddress() || a.isSiteLocalAddress()
                || a.isMulticastAddress()) {
            return false;
        }
        byte[] b = a.getAddress();
        if (a instanceof Inet6Address) {
            return (b[0] & 0xfe) != 0xfc; // fc00::/7 unique local
        }
        int first = b[0] & 0xff;
        int second = b[1] & 0xff;
        return first != 0 && first < 224                         // 0/8, multicast and reserved
                && !(first == 100 && second >= 64 && second < 128) // 100.64/10 carrier-grade NAT
                && !(first == 169 && second == 254)               // link-local (cloud metadata)
                && !(first == 198 && (second == 18 || second == 19)); // benchmarking
    }

    /** Title, meta description and body text without markup, scripts or styles; at most {@value #MAX_TEXT} chars. */
    static String visibleText(String html) {
        StringBuilder out = new StringBuilder();
        Matcher title = TITLE.matcher(html);
        if (title.find()) {
            out.append(clean(title.group(1))).append('\n');
        }
        Matcher description = DESCRIPTION.matcher(html);
        if (description.find()) {
            out.append(clean(description.group(1))).append('\n');
        }
        String body = HIDDEN.matcher(COMMENT.matcher(html).replaceAll(" ")).replaceAll(" ");
        body = TITLE.matcher(body).replaceAll(" ");
        out.append(clean(body));
        String text = out.toString().strip();
        return text.length() > MAX_TEXT ? text.substring(0, MAX_TEXT) : text;
    }

    private static String clean(String fragment) {
        String s = TAG.matcher(fragment).replaceAll(" ");
        s = NUMERIC_ENTITY.matcher(s).replaceAll(m -> {
            try {
                int cp = Integer.parseInt(m.group(2), m.group(1).isEmpty() ? 10 : 16);
                return Matcher.quoteReplacement(Character.isValidCodePoint(cp) ? Character.toString(cp) : " ");
            } catch (NumberFormatException e) {
                return " ";
            }
        });
        s = s.replace("&nbsp;", " ").replace("&lt;", "<").replace("&gt;", ">").replace("&quot;", "\"")
                .replace("&#39;", "'").replace("&apos;", "'").replace("&amp;", "&");
        return SPACE.matcher(s).replaceAll(" ").strip();
    }
}
